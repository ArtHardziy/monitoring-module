package io.github.monitoring.autoconfigure;

import io.github.monitoring.aspect.DeclarativeMetricsAspect;
import io.github.monitoring.gauge.GaugeAnnotationBeanPostProcessor;
import io.github.monitoring.support.SpelEvaluator;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.autoconfigure.metrics.MetricsAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.metrics.export.prometheus.PrometheusMetricsExportAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Wires the monitoring module. Active whenever a {@link MeterRegistry} can exist and
 * {@code monitoring.enabled} is not explicitly {@code false}. Runs after Spring Boot's
 * metrics/Prometheus auto-configuration so it can customise the registry they create.
 */
@AutoConfiguration(after = {MetricsAutoConfiguration.class, PrometheusMetricsExportAutoConfiguration.class})
@ConditionalOnClass(MeterRegistry.class)
@ConditionalOnProperty(prefix = "monitoring", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties(MonitoringProperties.class)
public class MonitoringAutoConfiguration {

    /** Adds the configured static common tags to every meter in the application. */
    @Bean
    public MeterRegistryCustomizer<MeterRegistry> monitoringCommonTags(MonitoringProperties properties) {
        return registry -> properties.getCommonTags()
                .forEach((key, value) -> registry.config().commonTags(key, value));
    }

    /** Turns on a percentile histogram for {@code http.server.requests} so Grafana can draw heatmaps. */
    @Bean
    @ConditionalOnProperty(prefix = "monitoring.http", name = "percentiles-histogram", matchIfMissing = true)
    public MeterRegistryCustomizer<MeterRegistry> httpServerRequestsHistogram() {
        return registry -> registry.config().meterFilter(new MeterFilter() {
            @Override
            public DistributionStatisticConfig configure(Meter.Id id, DistributionStatisticConfig config) {
                if ("http.server.requests".equals(id.getName())) {
                    return DistributionStatisticConfig.builder()
                            .percentilesHistogram(true)
                            .build()
                            .merge(config);
                }
                return config;
            }
        });
    }

    @Bean
    public SpelEvaluator monitoringSpelEvaluator() {
        return new SpelEvaluator();
    }

    @Bean
    @ConditionalOnClass(Aspect.class)
    @ConditionalOnBean(MeterRegistry.class)
    @ConditionalOnProperty(prefix = "monitoring.annotations", name = "enabled", matchIfMissing = true)
    public DeclarativeMetricsAspect declarativeMetricsAspect(MeterRegistry registry,
                                                             SpelEvaluator spelEvaluator,
                                                             MonitoringProperties properties) {
        return new DeclarativeMetricsAspect(registry, spelEvaluator, properties.getMetricPrefix());
    }

    @Bean
    @ConditionalOnProperty(prefix = "monitoring.annotations", name = "enabled", matchIfMissing = true)
    static GaugeAnnotationBeanPostProcessor gaugeAnnotationBeanPostProcessor(
            ObjectProvider<MeterRegistry> registryProvider,
            ObjectProvider<MonitoringProperties> propertiesProvider) {
        return new GaugeAnnotationBeanPostProcessor(registryProvider, propertiesProvider);
    }
}
