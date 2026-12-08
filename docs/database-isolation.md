# Database Isolation, Connection Pooling & Backup Strategy

This document describes the production PostgreSQL architecture for **ResQNow**, covering per-service database instance isolation, PgBouncer connection pooling, and Point-In-Time Recovery (PITR).

---

## 1. Separate PostgreSQL Instances per Service

In local development (`infra/compose.yaml`), `auth-service`, `incident-service`, and `geolocation-service` share a single PostgreSQL container (`postgres-resqnow`) with three logical databases (`resqnow_auth`, `resqnow_incident`, `resqnow_geolocation`).

In **production**, each microservice owns a **dedicated PostgreSQL instance** (Database-per-Service pattern):

| Service | Instance | Database | Extensions | Workload Profile |
|---|---|---|---|---|
| `auth-service` | `pg-auth` | `resqnow_auth` | — | Low-latency OLTP, user credentials, refresh tokens |
| `incident-service` | `pg-incident` | `resqnow_incident` | — | Transactional incident lifecycle & dispatch state |
| `geolocation-service` | `pg-geolocation` | `resqnow_geolocation` | `postgis`, `pg_cron` | High-frequency spatial writes (`gps-locations`) & `ST_DWithin` queries |

### Rationale for Physical Isolation

1. **Blast Radius Containment**: High-throughput GPS ingestion or `CLUSTER` maintenance on `pg-geolocation` cannot exhaust IOPS, CPU, or connection slots for `pg-auth` or `pg-incident`.
2. **Independent Scaling**: `pg-geolocation` can be scaled with faster NVMe storage and more RAM for GiST index caching independently of `pg-auth`.
3. **Security & Credential Boundaries**: Each service connects only to its own host with least-privilege credentials; compromise of one service does not expose another service's data.
4. **Extension & Maintenance Isolation**: `postgis` and `pg_cron` tuning parameters (e.g., `shared_preload_libraries`, `work_mem`, `maintenance_work_mem`) are applied only where needed.

---

## 2. Connection Pooling with PgBouncer

Each PostgreSQL instance is fronted by **PgBouncer** to decouple application connection counts (HikariCP across horizontally scaled pods) from PostgreSQL backend processes.

### Pooling Mode & Configuration

Use **`pool_mode = transaction`** for stateless Spring Boot microservices:

```ini
[databases]
resqnow_geolocation = host=pg-geolocation.internal port=5432 dbname=resqnow_geolocation

[pgbouncer]
listen_addr = 0.0.0.0
listen_port = 6432
auth_type = scram-sha-256
auth_file = /etc/pgbouncer/userlist.txt

pool_mode = transaction
max_client_conn = 500
default_pool_size = 40
min_pool_size = 10
reserve_pool_size = 10
reserve_pool_timeout = 3
server_idle_timeout = 60
```

### Spring Boot / HikariCP Compatibility

When connecting through PgBouncer in `transaction` mode:

- Disable server-side prepared statements in the JDBC URL so prepared statements are not pinned across transactions on different backend connections:
  ```
  jdbc:postgresql://pgbouncer-geolocation:6432/resqnow_geolocation?prepareThreshold=0
  ```
- Keep per-pod HikariCP `maximum-pool-size` modest (e.g., `10–15`) so total client connections stay well below `max_client_conn`.
- Set `max_connections` on PostgreSQL slightly above `default_pool_size + reserve_pool_size + admin_slots` (e.g., `100`).

---

## 3. PITR & Backup Strategy

Every production PostgreSQL instance uses continuous WAL archiving and scheduled base backups via **pgBackRest** (or **WAL-G**) backed by durable object storage (e.g., S3 with versioning and server-side encryption).

### Objectives

- **RPO (Recovery Point Objective)**: `< 1 minute` (continuous WAL archiving with `archive_timeout = 60s`)
- **RTO (Recovery Time Objective)**: `< 15 minutes` for single-instance restore

### PostgreSQL WAL Configuration

```ini
wal_level = replica
archive_mode = on
archive_command = 'pgbackrest --stanza=resqnow-geo archive-push %p'
archive_timeout = 60
max_wal_senders = 5
```

### Backup Schedule

| Backup Type | Frequency | Retention | Storage |
|---|---|---|---|
| Full Base Backup | Weekly (Sunday 02:00 UTC) | 4 weeks | S3 (`pgbackrest` repo) |
| Differential Backup | Daily (02:00 UTC, Mon–Sat) | 14 days | S3 (`pgbackrest` repo) |
| Continuous WAL Segments | Continuous (`<= 60s`) | 14 days | S3 (`pgbackrest` repo) |

### Point-In-Time Recovery (PITR) Procedure

To restore an instance (e.g., `resqnow-geo`) to a specific timestamp before an accidental `DROP` or data corruption:

```bash
# 1. Stop PostgreSQL on the target node
systemctl stop postgresql

# 2. Restore base backup and replay WAL up to the target timestamp
pgbackrest --stanza=resqnow-geo \
  --type=time \
  --target="2026-11-30 14:25:00+00" \
  --target-action=promote \
  restore

# 3. Start PostgreSQL and verify data consistency
systemctl start postgresql
```

### Backup Verification

- Run automated weekly restore drills into an isolated staging instance (`pgbackrest check` + schema/row-count validation) to guarantee backups are restorable.
- Alert if `pgbackrest` last successful backup age exceeds `26 hours` or if `archive_command` fails.
