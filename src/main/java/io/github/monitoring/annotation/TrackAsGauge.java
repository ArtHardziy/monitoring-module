package io.github.monitoring.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Exposes the value returned by a no-argument bean method as a Micrometer {@code Gauge}.
 * The method is polled by the metrics backend whenever metrics are scraped, so the gauge
 * always reflects the current value — e.g. queue depth, cache size, active sessions.
 *
 * <pre>{@code
 * @Component
 * class OrderQueue {
 *     @TrackAsGauge(value = "orders.queue.depth", description = "Pending orders")
 *     public int depth() { return pending.size(); }
 * }
 * }</pre>
 *
 * <p>The annotated method must take no arguments and return a {@link Number} (or a
 * primitive numeric type).
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface TrackAsGauge {

    /**
     * Gauge name. When empty, derived from the declaring class and method. The
     * configured {@code monitoring.metric-prefix} is prepended.
     */
    String value() default "";

    /** Human-readable description attached to the meter. */
    String description() default "";

    /** Extra static tags as alternating key/value pairs. */
    String[] extraTags() default {};
}
