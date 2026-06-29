package io.github.monitoring.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Records a Micrometer {@code Timer} around the annotated method (or every public method
 * of an annotated type), giving you latency, throughput and error rate from a single
 * declaration.
 *
 * <p>The recorded timer carries the tags {@code class}, {@code method},
 * {@code result} ({@code success}/{@code failure}) and {@code exception} (the thrown
 * exception's simple name, or {@code none}), so the standard Grafana panels shipped with
 * this module work out of the box.
 *
 * <pre>{@code
 * @Measured(value = "orders.checkout", percentilesHistogram = true)
 * public Receipt checkout(Cart cart) { ... }
 * }</pre>
 *
 * <p>Add it once; touch the business logic no further.
 */
@Documented
@Inherited
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface Measured {

    /**
     * Base metric name. When empty, a name is derived from the declaring class and
     * method (e.g. {@code order_service.checkout}). The configured
     * {@code monitoring.metric-prefix} is prepended in either case.
     */
    String value() default "";

    /** Human-readable description attached to the meter. */
    String description() default "";

    /**
     * Extra static tags as alternating key/value pairs,
     * e.g. {@code {"area", "billing", "tier", "gold"}}.
     */
    String[] extraTags() default {};

    /**
     * Publish a Prometheus histogram (buckets) so Grafana can compute server-side
     * percentiles and heatmaps. Off by default to keep cardinality low.
     */
    boolean percentilesHistogram() default false;

    /**
     * Use a {@code LongTaskTimer} instead of a regular timer. Useful for long-running
     * methods where you want to observe in-flight duration, not just completed calls.
     */
    boolean longTask() default false;
}
