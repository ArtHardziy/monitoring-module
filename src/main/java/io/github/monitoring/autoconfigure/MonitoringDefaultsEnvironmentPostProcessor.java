package io.github.monitoring.autoconfigure;

import java.util.HashMap;
import java.util.Map;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Contributes sensible monitoring defaults as the <em>lowest-priority</em> property
 * source, so simply adding the dependency exposes a working Prometheus scrape endpoint
 * and useful histograms — yet the consuming application can still override every value
 * in its own {@code application.yml}.
 */
public class MonitoringDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String PROPERTY_SOURCE_NAME = "monitoring-module-defaults";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (environment.getPropertySources().contains(PROPERTY_SOURCE_NAME)) {
            return;
        }
        Map<String, Object> defaults = new HashMap<>();

        // Expose the endpoints monitoring needs out of the box.
        defaults.put("management.endpoints.web.exposure.include", "health,info,metrics,prometheus");
        defaults.put("management.endpoint.health.probes.enabled", "true");

        // Percentile histogram + SLO buckets for HTTP latency (Grafana heatmaps / server-side quantiles).
        defaults.put("management.metrics.distribution.percentiles-histogram.http.server.requests", "true");

        // Tag every meter with the application name when one is configured downstream.
        defaults.put("management.metrics.tags.application", "${spring.application.name:application}");

        // Add last => application's own property sources take precedence.
        environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, defaults));
    }

    @Override
    public int getOrder() {
        // Run late so our source ends up below the application's config data sources.
        return Ordered.LOWEST_PRECEDENCE;
    }
}
