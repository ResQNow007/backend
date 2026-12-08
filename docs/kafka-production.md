# Kafka Production Architecture & Operations

This document defines the production Apache Kafka topology, durability settings, Dead Letter Topic (DLT) handling, and consumer lag monitoring for **ResQNow** (`incident-service` and `geolocation-service`).

---

## 1. 3-Broker KRaft Cluster Configuration

In development (`infra/compose.yaml`), Kafka runs as a single combined `broker,controller` node (`apache/kafka:3.7.0`). In production, Kafka runs in **KRaft mode (ZooKeeper-less)** across **3 dedicated nodes** (`kafka-1`, `kafka-2`, `kafka-3`), each acting as both broker and controller quorum voter.

### Key Broker & Controller Properties

| Property | Value | Purpose |
|---|---|---|
| `process.roles` | `broker,controller` | Combined KRaft broker + controller role per node |
| `node.id` | `1`, `2`, `3` | Unique node identifier |
| `controller.quorum.voters` | `1@kafka-1:9093,2@kafka-2:9093,3@kafka-3:9093` | 3-node Raft quorum (tolerates 1 node loss) |
| `controller.listener.names` | `CONTROLLER` | Dedicated internal listener for quorum traffic |
| `listeners` | `INTERNAL://:9092,CONTROLLER://:9093` | Separate client and controller ports |
| `inter.broker.listener.name` | `INTERNAL` | Listener used for inter-broker replication |
| `listener.security.protocol.map` | `CONTROLLER:SASL_SSL,INTERNAL:SASL_SSL` | Encrypted & authenticated communication in prod |
| `default.replication.factor` | `3` | Default replication for auto-created topics |
| `offsets.topic.replication.factor` | `3` | Replicate `__consumer_offsets` across all 3 brokers |
| `transaction.state.log.replication.factor` | `3` | Replicate transaction coordinator state |
| `transaction.state.log.min.isr` | `2` | Minimum in-sync replicas for transaction log |
| `unclean.leader.election.enable` | `false` | Prevent out-of-sync replicas from becoming leader |

### Example Node Environment (`kafka-1`)

```properties
KAFKA_NODE_ID=1
KAFKA_PROCESS_ROLES=broker,controller
KAFKA_CONTROLLER_QUORUM_VOTERS=1@kafka-1:9093,2@kafka-2:9093,3@kafka-3:9093
KAFKA_LISTENERS=INTERNAL://0.0.0.0:9092,CONTROLLER://0.0.0.0:9093
KAFKA_ADVERTISED_LISTENERS=INTERNAL://kafka-1.internal:9092
KAFKA_CONTROLLER_LISTENER_NAMES=CONTROLLER
KAFKA_INTER_BROKER_LISTENER_NAME=INTERNAL
KAFKA_DEFAULT_REPLICATION_FACTOR=3
KAFKA_MIN_INSYNC_REPLICAS=2
KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR=3
KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR=3
KAFKA_TRANSACTION_STATE_LOG_MIN_ISR=2
KAFKA_UNCLEAN_LEADER_ELECTION_ENABLE=false
```

---

## 2. Durability: `replication.factor=3` & `min.insync.replicas=2`

To guarantee zero data loss while maintaining availability during a single-broker failure or rolling restart:

- **`replication.factor=3`**: Every partition has 1 leader and 2 followers distributed across the 3 brokers.
- **`min.insync.replicas=2`**: At least 2 replicas (the leader + 1 follower) must acknowledge a write before it is considered committed.
- **Producer `acks=all`**: Producers (`GpsLocationProducer`, incident event producers) must configure `spring.kafka.producer.acks=all` (default in Kafka 3.x+) and `enable.idempotence=true`.

### Failure Behavior Matrix

| Brokers Online | In-Sync Replicas (ISR) | Writes (`acks=all`) | Reads |
|---|---|---|---|
| 3 / 3 | 3 | Succeed | Succeed |
| 2 / 3 | 2 | Succeed (`>= min.insync.replicas`) | Succeed |
| 1 / 3 | 1 | Rejected (`NotEnoughReplicasException`) | Succeed for committed offsets |

### Topic Sizing Guidelines

| Topic | Partitions | `replication.factor` | `min.insync.replicas` | Retention |
|---|---|---|---|---|
| `gps-locations` | 12 (prod) / 3 (dev) | 3 | 2 | 24h |
| `gps-locations.DLT` | 1 | 3 | 2 | 14d |

> **Note**: `gps-locations` is keyed by `userId` to preserve per-user chronological ordering within a partition.

---

## 3. Dead Letter Topic (DLT) Handling

`geolocation-service` uses a batch `ConcurrentKafkaListenerContainerFactory` (`KafkaConsumerConfig`) configured with:

- `setBatchListener(true)`
- `DefaultErrorHandler` backed by `FixedBackOff(1000L, 3L)` (3 retries at 1-second intervals)
- `DeadLetterPublishingRecoverer` routing exhausted records to `<topic>.DLT` (partition `0` of `gps-locations.DLT`)

### Operational Runbook for DLT Messages

1. **Inspect failed records** (headers include `kafka_dlt-exception-message`, `kafka_dlt-exception-stacktrace`, `kafka_dlt-original-topic`, and `kafka_dlt-original-offset`):
   ```bash
   kafka-console-consumer.sh \
     --bootstrap-server kafka-1.internal:9092 \
     --topic gps-locations.DLT \
     --from-beginning \
     --property print.headers=true \
     --property print.key=true
   ```
2. **Triage**: Identify whether failures are caused by schema/deserialization errors (poison pills) or transient downstream DB outages.
3. **Replay**: After fixing the root cause, replay valid messages back to `gps-locations` or discard unrecoverable payloads.

---

## 4. Consumer Lag Monitoring

Monitoring consumer lag ensures `geolocation-service-group` keeps up with real-time GPS ingestion without falling behind the 90-second freshness window (`geolocation.dispatch.location-max-age=PT90S`).

### CLI Inspection

```bash
kafka-consumer-groups.sh \
  --bootstrap-server kafka-1.internal:9092 \
  --describe \
  --group geolocation-service-group
```

Key columns to watch: `CURRENT-OFFSET`, `LOG-END-OFFSET`, and `LAG`.

### Metrics & Alerting (Prometheus + Grafana)

Export broker and consumer group metrics via **Kafka Exporter** (or **JMX Exporter** + Spring Boot Actuator Micrometer):

- **Metric**: `kafka_consumergroup_lag{consumergroup="geolocation-service-group", topic="gps-locations"}`
- **DLT Metric**: `kafka_topic_partition_current_offset{topic="gps-locations.DLT"}`

| Alert | Condition | Severity | Action |
|---|---|---|---|
| High Consumer Lag | `lag > 5000` for `> 2m` | Warning | Scale `geolocation-service` replicas (up to partition count) |
| Critical Consumer Lag | `lag > 25000` for `> 5m` | Critical | Page on-call; check PostgreSQL/PostGIS write latency |
| DLT Growth | `increase(kafka_topic_partition_current_offset{topic="gps-locations.DLT"}[5m]) > 0` | Warning | Inspect `gps-locations.DLT` headers for poison pills or DB errors |
| Under-Replicated Partitions | `kafka_server_replicamanager_underreplicatedpartitions > 0` for `> 1m` | Critical | Check broker health, disk I/O, and network connectivity |
