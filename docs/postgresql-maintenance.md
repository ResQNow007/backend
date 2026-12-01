# PostgreSQL & PostGIS Maintenance Guide

This document defines the maintenance, storage optimization, and time-series partitioning strategies for `geolocation-service` (`resqnow_geolocation`), building on Flyway migrations `V1__create_geolocation_schema.sql` and `V2__spatial_geohash_and_cluster.sql`.

---

## 1. Table Storage Tuning: `fillfactor=90` on `user_locations`

`user_locations` receives continuous position updates (`UPDATE user_locations SET location = ..., accuracy = ..., updated_at = ... WHERE user_id = ...`).

Setting **`fillfactor = 90`** reserves 10% free space on every 8 KB heap page so PostgreSQL can perform **HOT (Heap-Only Tuple)** updates when the indexed columns (`user_id`, `location`, `updated_at`, `tile`) do not move off-page—or at minimum keeps new tuple versions on the same page, reducing page splits and heap bloat.

```sql
ALTER TABLE user_locations SET (fillfactor = 90);
```

To rewrite existing pages with the new fillfactor immediately, run `VACUUM FULL user_locations;` or `CLUSTER user_locations USING idx_user_locations_location_gist;` during a maintenance window.

> **Note**: Because `location` and `updated_at` are indexed, updates to those columns are not purely HOT, but leaving 10% free page space still keeps updated tuples on the same heap page, improving spatial locality between `CLUSTER` runs and minimizing FSM (Free Space Map) contention.

---

## 2. Periodic `CLUSTER` with `pg_cron`

`V2__spatial_geohash_and_cluster.sql` orders `user_locations` physically on disk using the PostGIS GiST index:

```sql
CLUSTER user_locations USING idx_user_locations_location_gist;
```

Because `CLUSTER` is a one-time operation (subsequent `INSERT`/`UPDATE` statements do not maintain physical clustering), `user_locations` gradually loses spatial locality under heavy GPS ingestion.

### Automated Scheduling via `pg_cron`

Enable `pg_cron` in `postgresql.conf`:

```ini
shared_preload_libraries = 'pg_cron'
cron.database_name = 'resqnow_geolocation'
```

Schedule an off-peak weekly (or daily) `CLUSTER` + `ANALYZE` job:

```sql
CREATE EXTENSION IF NOT EXISTS pg_cron;

SELECT cron.schedule(
    'cluster-user-locations-weekly',
    '0 3 * * 0',  -- Every Sunday at 03:00 UTC
    $$CLUSTER user_locations USING idx_user_locations_location_gist; ANALYZE user_locations;$$
);
```

### Locking Considerations & Zero-Downtime Alternative

- `CLUSTER` acquires an **`ACCESS EXCLUSIVE`** lock on `user_locations`, blocking reads and writes for the duration of the rewrite.
- Because `user_locations` stores only **one current row per active user**, the table remains small and `CLUSTER` typically completes in seconds.
- If `user_locations` grows large enough that an `ACCESS EXCLUSIVE` lock impacts SLA, replace `CLUSTER` with **`pg_repack`** (`pg_repack --table user_locations --order-by ...`) for online, non-blocking table reorganization.

### Autovacuum Tuning for High-Churn `user_locations`

Complement `CLUSTER` with aggressive per-table autovacuum settings so dead tuples from frequent GPS updates are reclaimed promptly:

```sql
ALTER TABLE user_locations SET (
    autovacuum_vacuum_scale_factor = 0.05,
    autovacuum_analyze_scale_factor = 0.02,
    autovacuum_vacuum_cost_limit = 1000
);
```

---

## 3. Time-Based Partitioning for GPS History

While `user_locations` holds only the **latest** position per user, storing historical GPS traces (for incident replay, audit trails, or analytics) requires a separate append-only table partitioned by time.

### Partitioned Table Schema

```sql
CREATE TABLE gps_location_history (
    id BIGSERIAL,
    user_id UUID NOT NULL,
    location GEOGRAPHY(POINT, 4326) NOT NULL,
    accuracy DOUBLE PRECISION NOT NULL,
    recorded_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id, recorded_at)
) PARTITION BY RANGE (recorded_at);

-- BRIN index for compact, sequential time-range scans
CREATE INDEX idx_gps_history_recorded_at_brin
    ON gps_location_history USING BRIN (recorded_at);

-- Composite index for per-user trace lookups
CREATE INDEX idx_gps_history_user_time
    ON gps_location_history (user_id, recorded_at DESC);
```

### Monthly Partition Management & Retention

Create partitions ahead of time (automated via `pg_partman` or a `pg_cron` job) and drop/archive expired partitions instantaneously without `VACUUM` overhead:

```sql
-- Example monthly partitions
CREATE TABLE gps_location_history_2026_11
    PARTITION OF gps_location_history
    FOR VALUES FROM ('2026-11-01 00:00:00+00') TO ('2026-12-01 00:00:00+00');

CREATE TABLE gps_location_history_2026_12
    PARTITION OF gps_location_history
    FOR VALUES FROM ('2026-12-01 00:00:00+00') TO ('2027-01-01 00:00:00+00');
```

### Retention Policy (90 Days)

Detaching and dropping an old partition is an instant metadata operation (`DROP TABLE` / `ALTER TABLE ... DETACH PARTITION CONCURRENTLY`), avoiding expensive `DELETE` + `VACUUM` cycles:

```sql
ALTER TABLE gps_location_history
    DETACH PARTITION gps_location_history_2026_08 CONCURRENTLY;

DROP TABLE gps_location_history_2026_08;
```
