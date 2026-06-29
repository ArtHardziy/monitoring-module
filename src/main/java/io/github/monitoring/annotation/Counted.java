package io.github.monitoring.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Increments a Micrometer {@code Counter} every time the annotated method is invoked.
 *
 * <p>The counter carries {@code class}, {@code method}, {@code result} and
 * {@code exception} tags, so you can chart total invocations as well as the failure
 * ratio without any additional code.
 *
 * <pre>{@code
 * @Counted("cache.evictions")
 * public void evict(String key) { ... }
 * }</pre>
 */
@Documented
@Inherited
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface Counted {

    /**
     * Counter name. When empty, derived from the declaring class and method. The
     * configured {@code monitoring.metric-prefix} is prepended.
     */
    String value() default "";

    /** Human-readable description attached to the meter. */
    String description() default "";

    /** Extra static tags as alternating key/value pairs. */
    String[] extraTags() default {};

    /**
     * When {@code true} (default) the counter is incremented even if the method threw.
     * When {@code false} only successful invocations are counted.
     */
    boolean countFailures() default true;
}
