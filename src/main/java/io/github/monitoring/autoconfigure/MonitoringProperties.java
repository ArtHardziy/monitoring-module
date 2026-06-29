package io.github.monitoring.autoconfigure;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for the monitoring module. Everything has a working default; override
 * only what you need under the {@code monitoring.*} prefix.
 */
@ConfigurationProperties(prefix = "monitoring")
public class MonitoringProperties {

    /** Master switch for the whole module. */
    private boolean enabled = true;

    /**
     * Optional prefix prepended to every metric produced by the declarative annotations
     * (e.g. {@code acme} -> {@code acme.orders.amount}). Empty by default.
     */
    private String metricPrefix = "";

    /** Static tags added to <em>all</em> meters in this application (e.g. team, module). */
    private Map<String, String> commonTags = new LinkedHashMap<>();

    private final Annotations annotations = new Annotations();
    private final Http http = new Http();
    private final Kafka kafka = new Kafka();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getMetricPrefix() {
        return metricPrefix;
    }

    public void setMetricPrefix(String metricPrefix) {
        this.metricPrefix = metricPrefix;
    }

    public Map<String, String> getCommonTags() {
        return commonTags;
    }

    public void setCommonTags(Map<String, String> commonTags) {
        this.commonTags = commonTags;
    }

    public Annotations getAnnotations() {
        return annotations;
    }

    public Http getHttp() {
        return http;
    }

    public Kafka getKafka() {
        return kafka;
    }

    /** Declarative-annotation support (the AOP aspect and gauge post-processor). */
    public static class Annotations {
        /** Enable the {@code @Measured}/{@code @Counted}/{@code @BusinessMetric}/{@code @TrackAsGauge} support. */
        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    /** Tuning for the auto-instrumented HTTP server metrics ({@code http.server.requests}). */
    public static class Http {
        /** Publish a percentile histogram so Grafana can compute server-side quantiles/heatmaps. */
        private boolean percentilesHistogram = true;

        public boolean isPercentilesHistogram() {
            return percentilesHistogram;
        }

        public void setPercentilesHistogram(boolean percentilesHistogram) {
            this.percentilesHistogram = percentilesHistogram;
        }
    }

    /** Kafka client metric binding (only effective when spring-kafka is on the classpath). */
    public static class Kafka {
        /** Enable binding of Kafka producer/consumer client metrics to the registry. */
        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }
}
