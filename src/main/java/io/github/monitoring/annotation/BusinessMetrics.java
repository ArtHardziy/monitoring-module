package io.github.monitoring.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Container for repeated {@link BusinessMetric} annotations. You normally don't use this
 * directly — just place several {@link BusinessMetric} annotations on the same method:
 *
 * <pre>{@code
 * @BusinessMetric(name = "tasks.entities.created", value = "#result.created", type = COUNTER)
 * @BusinessMetric(name = "tasks.entities.updated", value = "#result.updated", type = COUNTER)
 * public TaskResult handle(Task task) { ... }
 * }</pre>
 */
@Documented
@Inherited
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface BusinessMetrics {

    BusinessMetric[] value();
}
