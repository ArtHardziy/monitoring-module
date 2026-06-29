# AGENTS.md

Guidance for AI coding agents (Claude Code, etc.) working in this repository.

## Project configuration

Agent/harness configuration lives in the [`.claude/`](./.claude) directory:

- [`.claude/settings.local.json`](./.claude/settings.local.json) — local, per-developer
  settings and tool permissions (git-ignored, not shared).
- Shared settings, custom commands, and agent definitions added later also live under
  [`.claude/`](./.claude). Treat that directory as the source of truth for how agents
  should behave in this repo.

## What this project is

`monitoring-module` is a **Java 17 / Spring Boot library** distributed as a single
dependency (a Spring Boot starter). Its goal: let a developer publish **custom and
business metrics to Spring Boot Actuator / Prometheus declaratively**, with the
absolute minimum of intrusion into existing business code.

The repository also ships **ready-to-import Grafana dashboards** (Prometheus data
source) covering REST latency/throughput, database access, JVM/memory, and
Kafka producers/consumers/topics/groups, plus a base for business metrics.

### Design principles

1. **Declarative first.** Prefer annotations (`@Measured`, `@Counted`,
   `@BusinessMetric`, `@TrackAsGauge`) and auto-configuration over code the consumer
   has to write by hand.
2. **Zero/low intrusion.** Adding the dependency + an annotation should be enough.
   Never force the consumer to wire `MeterRegistry` manually for the common cases.
3. **One dependency.** Consumers add a single starter; Actuator, Micrometer and the
   Prometheus registry come transitively.
4. **Optional integrations stay optional.** Kafka/JDBC instrumentation is wired only
   when those libraries are on the classpath (`@ConditionalOnClass`).
5. **Sensible defaults, full overridability.** Everything is configurable through the
   `monitoring.*` properties, but works out of the box.

## Repository layout

```
monitoring-module/
├── pom.xml                       # Maven build (Java 17, Spring Boot 3.x)
├── src/main/java/...             # library source (annotations, aspects, autoconfig)
├── src/main/resources/META-INF/  # Spring Boot auto-configuration registration
├── src/test/java/...             # tests
└── grafana/                      # importable dashboards + provisioning
```

## Conventions for agents

- **Target Java 17** (compile with `--release 17`) even though a newer JDK may be
  installed locally. Do not use APIs newer than Java 17.
- **Build:** `mvn -q verify`. Keep the build green; add tests for new behavior.
- **Metric naming:** dot-separated, lowercase, no high-cardinality tags (no raw IDs,
  emails, full URLs). Follow Micrometer naming conventions.
- **Public API stability:** annotations and `monitoring.*` properties are the public
  contract — change them deliberately and document changes.
- **Dashboards:** keep `grafana/dashboards/*.json` importable as-is; parameterize the
  data source with a `${DS_PROMETHEUS}` template variable.
- Match the style of surrounding code; don't introduce new frameworks without reason.
