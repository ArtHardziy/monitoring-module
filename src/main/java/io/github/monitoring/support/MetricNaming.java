package io.github.monitoring.support;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Tags;
import org.springframework.util.StringUtils;

/**
 * Helpers for deriving conventional, low-cardinality metric names and tags.
 *
 * <p>Names are dot-separated, lowercase {@code snake_case} segments — the shape
 * Micrometer maps cleanly onto Prometheus.
 */
public final class MetricNaming {

    private MetricNaming() {
    }

    /**
     * Resolve the final metric name: use {@code explicitName} when provided, otherwise
     * derive {@code <class>.<method>} from the target method. The {@code prefix} (may be
     * empty) is prepended with a dot separator.
     */
    public static String resolve(String prefix, String explicitName, Method method) {
        String base = StringUtils.hasText(explicitName)
                ? explicitName.trim()
                : toSnake(method.getDeclaringClass().getSimpleName()) + "." + toSnake(method.getName());
        if (StringUtils.hasText(prefix)) {
            String p = prefix.trim();
            return p.endsWith(".") ? p + base : p + "." + base;
        }
        return base;
    }

    /**
     * Build {@link Tags} from an alternating key/value array. Odd/blank entries are
     * skipped defensively so a malformed annotation can never break the application.
     */
    public static Tags toTags(String[] keyValuePairs) {
        if (keyValuePairs == null || keyValuePairs.length == 0) {
            return Tags.empty();
        }
        List<Tag> tags = new ArrayList<>(keyValuePairs.length / 2);
        for (int i = 0; i + 1 < keyValuePairs.length; i += 2) {
            String key = keyValuePairs[i];
            String value = keyValuePairs[i + 1];
            if (StringUtils.hasText(key) && value != null) {
                tags.add(Tag.of(key.trim(), value));
            }
        }
        return Tags.of(tags);
    }

    /** Convert {@code CamelCase} / {@code camelCase} to {@code snake_case}. */
    public static String toSnake(String input) {
        if (!StringUtils.hasText(input)) {
            return input;
        }
        StringBuilder sb = new StringBuilder(input.length() + 4);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0) {
                    sb.append('_');
                }
                sb.append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
