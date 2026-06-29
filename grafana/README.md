# Grafana dashboards

Ready-to-import Prometheus dashboards for any Spring Boot service using the
`monitoring-spring-boot-starter`.

## Dashboards

| File | Covers |
|------|--------|
| [`jvm-runtime.json`](dashboards/jvm-runtime.json) | Heap/non-heap memory, CPU, GC pauses, threads, allocation, file descriptors |
| [`http-rest.json`](dashboards/http-rest.json) | REST request rate, error rate, p50/p95/p99 latency, heatmap, top endpoints |
| [`database.json`](dashboards/database.json) | HikariCP pool (active/idle/pending), acquire/usage time, timeouts, annotated repo latency |
| [`kafka.json`](dashboards/kafka.json) | Consumer throughput & lag, partitions/connections, `@KafkaListener` timing/errors, producer send/error/retry rate, throughput |
| [`business-metrics.json`](dashboards/business-metrics.json) | Generic template for `@BusinessMetric` / `@Counted` / `@Measured` metrics — pick a metric from the dropdown |

Every dashboard exposes a `datasource` (Prometheus) variable and an `application`
filter, so a single import works across all your services.

## Try it locally

```bash
docker compose -f grafana/docker-compose.yml up -d
# Grafana:    http://localhost:3000  (admin / admin)
# Prometheus: http://localhost:9090
```

Edit [`prometheus.yml`](prometheus.yml) so the scrape target points at your app's
`/actuator/prometheus` endpoint. The data source and all dashboards are provisioned
automatically.

## Import manually (existing Grafana)

1. **Dashboards → Import**, upload a JSON file (or paste its contents).
2. Select your Prometheus data source when prompted.

## Metric prerequisites

These dashboards assume standard Micrometer/Actuator metric names:

- **HTTP** — `http_server_requests_seconds_*` (built into Spring Boot Web).
- **JVM** — `jvm_*`, `process_*`, `system_*` (Actuator JVM/system binders, on by default).
- **Database** — `hikaricp_connections*` (present when using the HikariCP pool).
- **Kafka** — `kafka_consumer_*` / `kafka_producer_*` / `spring_kafka_listener_seconds_*`
  (present when `spring-kafka` is used and a `MeterRegistry` bean exists).

The starter turns on percentile histograms for `http.server.requests` so the latency
quantile panels and heatmap work without extra configuration. To get histogram-based
percentiles for your own `@Measured` methods, set `percentilesHistogram = true` on the
annotation.
