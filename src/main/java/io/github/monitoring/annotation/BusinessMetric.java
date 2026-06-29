package io.github.monitoring.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Publishes a <em>business</em> value extracted from the method's arguments or return
 * value, without writing any metric code by hand.
 *
 * <p>The numeric value is taken from a SpEL expression evaluated against the method
 * invocation. Available variables: {@code #result} (the return value), each argument by
 * its parameter name (e.g. {@code #order}), and {@code #args} (the argument array).
 *
 * <pre>{@code
 * // Record the distribution of order amounts, tagged by currency:
 * @BusinessMetric(
 *     name  = "orders.amount",
 *     value = "#result.totalAmount",
 *     tags  = {"currency", "#result.currency", "channel", "'web'"})
 * public Order placeOrder(NewOrder request) { ... }
 * }</pre>
 *
 * <p>Tag values are SpEL too: use {@code 'literal'} for constants and {@code #expr} for
 * dynamic ones. Keep tag cardinality low — never tag by raw id, email or full URL.
 */
@Documented
@Inherited
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Repeatable(BusinessMetrics.class)
public @interface BusinessMetric {

    /**
     * Metric name. The configured {@code monitoring.metric-prefix} is prepended.
     */
    String name();

    /**
     * SpEL expression yielding the numeric value to record. When omitted, the metric
     * behaves as a plain occurrence counter (records {@code 1} per invocation).
     */
    String value() default "";

    /** Human-readable description attached to the meter. */
    String description() default "";

    /**
     * Tags as alternating key / SpEL-value pairs. Constant values must be quoted
     * ({@code "'web'"}); dynamic values reference invocation variables ({@code "#result.currency"}).
     */
    String[] tags() default {};

    /** How the extracted value is recorded. */
    MetricType type() default MetricType.SUMMARY;

    /** Only publish the metric when the method completed successfully. */
    boolean onlyOnSuccess() default true;

    /** Recording strategy for a {@link BusinessMetric}. */
    enum MetricType {
        /** Record into a {@code DistributionSummary} (good for amounts, sizes, scores). */
        SUMMARY,
        /** Increment a {@code Counter} by the extracted value (good for cumulative totals). */
        COUNTER
    }
}
