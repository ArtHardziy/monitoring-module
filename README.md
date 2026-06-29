# monitoring-module

A **Java 17 / Spring Boot** library that lets you publish **custom and business metrics
to Actuator / Prometheus declaratively** — add one dependency, sprinkle a few
annotations, and your metrics show up. No `MeterRegistry` wiring, no boilerplate in your
business code.

Ships with **ready-to-import Grafana dashboards** for REST, JVM/memory, database and
Kafka, plus a generic template for your own business metrics.

> Maven coordinates are `io.github.monitoring:monitoring-spring-boot-starter` by default —
> rename the `groupId`/`artifactId` in [`pom.xml`](pom.xml) to your organisation before publishing.

## Why

- **Declarative first** — annotations instead of hand-written meter code.
- **Low intrusion** — adding the dependency + an annotation is the whole integration.
- **One dependency** — Actuator, Micrometer and the Prometheus registry come transitively;
  `/actuator/prometheus` is exposed out of the box.
- **Batteries included** — Grafana dashboards that work the moment metrics flow.

## Install

```xml
<dependency>
    <groupId>io.github.monitoring</groupId>
    <artifactId>monitoring-spring-boot-starter</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

That's it. On startup the module exposes `health,info,metrics,prometheus`, tags every
meter with `application=${spring.application.name}`, and enables a latency histogram for
`http.server.requests`. Anything you set in your own `application.yml` overrides these
defaults.

## Annotations

> 📖 **Подробные примеры на русском** (Kafka-консьюмеры, операции с БД, бизнес-метрики,
> периодическая выгрузка состояния БД и скедулер удаления) — в
> [`docs/EXAMPLES.ru.md`](docs/EXAMPLES.ru.md).

### `@Measured` — latency, throughput & errors from one annotation

```java
@Measured(value = "orders.checkout", percentilesHistogram = true)
public Receipt checkout(Cart cart) { ... }
```

Records a timer tagged `class`, `method`, `result` (`success`/`failure`) and `exception`.
Put it on a **type** to measure every method of that bean.

### `@Counted` — count invocations

```java
@Counted("cache.evictions")
public void evict(String key) { ... }
```

### `@BusinessMetric` — publish a value pulled from args/return via SpEL

```java
@BusinessMetric(
    name  = "orders.amount",
    value = "#result.totalAmount",
    tags  = {"currency", "#result.currency", "channel", "'web'"})
public Order placeOrder(NewOrder request) { ... }
```

`#result` is the return value; each parameter is available by name (e.g. `#request`).
Tag values are SpEL — quote literals (`'web'`), reference variables with `#`. Default
recording is a `DistributionSummary`; use `type = COUNTER` to increment by the value.
The annotation is **repeatable** — stack several on one method to report multiple
business values (e.g. entities created *and* updated) from a single call.

### `@TrackAsGauge` — expose a live value

```java
@Component
class OrderQueue {
    @TrackAsGauge(value = "orders.queue.depth", description = "Pending orders")
    public int depth() { return pending.size(); }
}
```

The no-arg, number-returning method is polled on every scrape.

## Configuration

All under the `monitoring.*` prefix; everything is optional.

| Property | Default | Description |
|----------|---------|-------------|
| `monitoring.enabled` | `true` | Master switch for the module |
| `monitoring.metric-prefix` | _(empty)_ | Prefix prepended to every annotation-based metric |
| `monitoring.common-tags.<k>` | — | Static tags added to **all** meters (e.g. `team`, `module`) |
| `monitoring.annotations.enabled` | `true` | Enable the AOP/annotation support |
| `monitoring.http.percentiles-histogram` | `true` | Histogram for `http.server.requests` |
| `monitoring.kafka.enabled` | `true` | Kafka client metric binding (needs `spring-kafka`) |

## Grafana dashboards

Import the JSON in [`grafana/dashboards/`](grafana/dashboards) or run the bundled stack:

```bash
docker compose -f grafana/docker-compose.yml up -d   # Grafana :3000, Prometheus :9090
```

See [`grafana/README.md`](grafana/README.md) for details.

## Build

```bash
mvn verify
```

Requires a JDK 17+ (the module is compiled with `--release 17`). Project layout and
contributor/agent notes live in [`AGENTS.md`](AGENTS.md).

## Status

`0.1.0-SNAPSHOT` — early but functional: declarative annotations, auto-configuration and
dashboards are in place. Public API (annotations + `monitoring.*` properties) may still
change before `1.0.0`.
