package io.github.monitoring.aspect;

import java.lang.reflect.Method;
import java.util.Set;

import io.github.monitoring.annotation.BusinessMetric;
import io.github.monitoring.annotation.BusinessMetrics;
import io.github.monitoring.annotation.Counted;
import io.github.monitoring.annotation.Measured;
import io.github.monitoring.support.MetricNaming;
import io.github.monitoring.support.SpelEvaluator;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.LongTaskTimer;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.annotation.AnnotatedElementUtils;

/**
 * Implements the declarative metric annotations ({@link Measured}, {@link Counted},
 * {@link BusinessMetric}) by advising the annotated beans. Each advice resolves its
 * annotation from the most specific target method, falling back to the declaring type
 * for {@link Measured}/{@link Counted}.
 *
 * <p>Instrumentation never alters business behaviour: the original return value and any
 * thrown exception are always propagated; metric recording happens in {@code finally}.
 */
@Aspect
public class DeclarativeMetricsAspect {

    private static final String RESULT_TAG = "result";
    private static final String EXCEPTION_TAG = "exception";
    private static final String SUCCESS = "success";
    private static final String FAILURE = "failure";
    private static final String NONE = "none";

    private final MeterRegistry registry;
    private final SpelEvaluator spel;
    private final String prefix;

    public DeclarativeMetricsAspect(MeterRegistry registry, SpelEvaluator spel, String metricPrefix) {
        this.registry = registry;
        this.spel = spel;
        this.prefix = metricPrefix == null ? "" : metricPrefix;
    }

    @Pointcut("@annotation(io.github.monitoring.annotation.Measured) "
            + "|| @within(io.github.monitoring.annotation.Measured)")
    void measuredPointcut() {
    }

    @Pointcut("@annotation(io.github.monitoring.annotation.Counted) "
            + "|| @within(io.github.monitoring.annotation.Counted)")
    void countedPointcut() {
    }

    @Around("measuredPointcut()")
    public Object aroundMeasured(ProceedingJoinPoint pjp) throws Throwable {
        Method method = targetMethod(pjp);
        Measured annotation = find(method, Measured.class);
        if (annotation == null) {
            return pjp.proceed();
        }
        String name = MetricNaming.resolve(prefix, annotation.value(), method);
        Tags extra = baseTags(method).and(MetricNaming.toTags(annotation.extraTags()));

        if (annotation.longTask()) {
            return recordLongTask(pjp, name, annotation.description(), extra);
        }
        return recordTimer(pjp, name, annotation.description(), extra, annotation.percentilesHistogram());
    }

    @Around("countedPointcut()")
    public Object aroundCounted(ProceedingJoinPoint pjp) throws Throwable {
        Method method = targetMethod(pjp);
        Counted annotation = find(method, Counted.class);
        if (annotation == null) {
            return pjp.proceed();
        }
        String name = MetricNaming.resolve(prefix, annotation.value(), method);
        Tags base = baseTags(method).and(MetricNaming.toTags(annotation.extraTags()));

        String exception = NONE;
        boolean failed = false;
        try {
            return pjp.proceed();
        } catch (Throwable t) {
            failed = true;
            exception = t.getClass().getSimpleName();
            throw t;
        } finally {
            if (!failed || annotation.countFailures()) {
                Counter.builder(name)
                        .description(emptyToNull(annotation.description()))
                        .tags(base)
                        .tag(RESULT_TAG, failed ? FAILURE : SUCCESS)
                        .tag(EXCEPTION_TAG, exception)
                        .register(registry)
                        .increment();
            }
        }
    }

    @Around("@annotation(io.github.monitoring.annotation.BusinessMetric) "
            + "|| @annotation(io.github.monitoring.annotation.BusinessMetrics)")
    public Object aroundBusinessMetric(ProceedingJoinPoint pjp) throws Throwable {
        Method method = targetMethod(pjp);
        Set<BusinessMetric> annotations = AnnotatedElementUtils.findMergedRepeatableAnnotations(
                method, BusinessMetric.class, BusinessMetrics.class);
        if (annotations.isEmpty()) {
            return pjp.proceed();
        }

        Object result = null;
        boolean failed = false;
        try {
            result = pjp.proceed();
            return result;
        } catch (Throwable t) {
            failed = true;
            throw t;
        } finally {
            for (BusinessMetric annotation : annotations) {
                if (!(failed && annotation.onlyOnSuccess())) {
                    recordBusiness(pjp, method, annotation, result);
                }
            }
        }
    }

    // --- recording helpers -------------------------------------------------

    private Object recordTimer(ProceedingJoinPoint pjp, String name, String description,
                               Tags base, boolean histogram) throws Throwable {
        long start = System.nanoTime();
        String exception = NONE;
        boolean failed = false;
        try {
            return pjp.proceed();
        } catch (Throwable t) {
            failed = true;
            exception = t.getClass().getSimpleName();
            throw t;
        } finally {
            Timer.builder(name)
                    .description(emptyToNull(description))
                    .tags(base)
                    .tag(RESULT_TAG, failed ? FAILURE : SUCCESS)
                    .tag(EXCEPTION_TAG, exception)
                    .publishPercentileHistogram(histogram)
                    .register(registry)
                    .record(System.nanoTime() - start, java.util.concurrent.TimeUnit.NANOSECONDS);
        }
    }

    private Object recordLongTask(ProceedingJoinPoint pjp, String name, String description,
                                  Tags base) throws Throwable {
        LongTaskTimer.Sample sample = LongTaskTimer.builder(name)
                .description(emptyToNull(description))
                .tags(base)
                .register(registry)
                .start();
        try {
            return pjp.proceed();
        } finally {
            sample.stop();
        }
    }

    private void recordBusiness(ProceedingJoinPoint pjp, Method method, BusinessMetric annotation, Object result) {
        Object[] args = pjp.getArgs();
        Tags tags = resolveSpelTags(annotation.tags(), method, args, result);
        String name = MetricNaming.resolve(prefix, annotation.name(), method);

        double value = annotation.value().isBlank()
                ? 1.0d
                : spel.evaluateAsDouble(annotation.value(), method, args, result);
        if (Double.isNaN(value)) {
            return; // value could not be resolved to a number — skip rather than emit noise
        }

        if (annotation.type() == BusinessMetric.MetricType.COUNTER) {
            Counter.builder(name)
                    .description(emptyToNull(annotation.description()))
                    .tags(tags)
                    .register(registry)
                    .increment(value);
        } else {
            DistributionSummary.builder(name)
                    .description(emptyToNull(annotation.description()))
                    .tags(tags)
                    .register(registry)
                    .record(value);
        }
    }

    private Tags resolveSpelTags(String[] pairs, Method method, Object[] args, Object result) {
        Tags tags = Tags.empty();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            String key = pairs[i];
            String valueExpr = pairs[i + 1];
            if (key != null && !key.isBlank() && valueExpr != null && !valueExpr.isBlank()) {
                tags = tags.and(key.trim(), spel.evaluateAsString(valueExpr, method, args, result));
            }
        }
        return tags;
    }

    // --- utilities ---------------------------------------------------------

    private static Tags baseTags(Method method) {
        return Tags.of("class", method.getDeclaringClass().getSimpleName(), "method", method.getName());
    }

    private static Method targetMethod(ProceedingJoinPoint pjp) {
        Method method = ((MethodSignature) pjp.getSignature()).getMethod();
        Object target = pjp.getTarget();
        return target != null ? AopUtils.getMostSpecificMethod(method, target.getClass()) : method;
    }

    private static <A extends java.lang.annotation.Annotation> A find(Method method, Class<A> type) {
        A onMethod = AnnotatedElementUtils.findMergedAnnotation(method, type);
        if (onMethod != null) {
            return onMethod;
        }
        return AnnotatedElementUtils.findMergedAnnotation(method.getDeclaringClass(), type);
    }

    private static String emptyToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }
}
