package io.github.monitoring.gauge;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.github.monitoring.annotation.TrackAsGauge;
import io.github.monitoring.autoconfigure.MonitoringProperties;
import io.github.monitoring.support.MetricNaming;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.ReflectionUtils;

/**
 * Scans every Spring bean for {@link TrackAsGauge}-annotated methods and registers a
 * Micrometer {@link Gauge} that polls each one. Registration is deferred until all
 * singletons are created ({@link SmartInitializingSingleton}) so the {@link MeterRegistry}
 * is guaranteed to be available and gauges hold a strong reference to the live bean.
 */
public class GaugeAnnotationBeanPostProcessor implements BeanPostProcessor, SmartInitializingSingleton {

    private final ObjectProvider<MeterRegistry> registryProvider;
    private final ObjectProvider<MonitoringProperties> propertiesProvider;
    private final List<GaugeBinding> bindings = new ArrayList<>();

    public GaugeAnnotationBeanPostProcessor(ObjectProvider<MeterRegistry> registryProvider,
                                            ObjectProvider<MonitoringProperties> propertiesProvider) {
        this.registryProvider = registryProvider;
        this.propertiesProvider = propertiesProvider;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        Class<?> targetClass = org.springframework.aop.support.AopUtils.getTargetClass(bean);
        ReflectionUtils.doWithMethods(targetClass, method -> {
            TrackAsGauge annotation = AnnotatedElementUtils.findMergedAnnotation(method, TrackAsGauge.class);
            if (annotation == null) {
                return;
            }
            if (method.getParameterCount() != 0) {
                throw new IllegalStateException("@TrackAsGauge method must take no arguments: " + method);
            }
            if (!Number.class.isAssignableFrom(boxed(method.getReturnType()))) {
                throw new IllegalStateException("@TrackAsGauge method must return a number: " + method);
            }
            ReflectionUtils.makeAccessible(method);
            bindings.add(new GaugeBinding(bean, method, annotation));
        });
        return bean;
    }

    @Override
    public void afterSingletonsInstantiated() {
        MeterRegistry registry = registryProvider.getIfAvailable();
        if (registry == null) {
            return;
        }
        MonitoringProperties properties = propertiesProvider.getIfAvailable();
        String prefix = properties != null ? properties.getMetricPrefix() : "";
        for (GaugeBinding binding : bindings) {
            String name = MetricNaming.resolve(prefix, binding.annotation.value(), binding.method);
            Tags tags = MetricNaming.toTags(binding.annotation.extraTags());
            Gauge.builder(name, binding.bean, b -> invoke(binding.method, b))
                    .description(binding.annotation.description().isBlank() ? null : binding.annotation.description())
                    .tags(tags)
                    .register(registry);
        }
    }

    private static double invoke(Method method, Object bean) {
        Object value = ReflectionUtils.invokeMethod(method, bean);
        return value instanceof Number number ? number.doubleValue() : Double.NaN;
    }

    private static Class<?> boxed(Class<?> type) {
        if (!type.isPrimitive()) {
            return type;
        }
        if (type == int.class) return Integer.class;
        if (type == long.class) return Long.class;
        if (type == double.class) return Double.class;
        if (type == float.class) return Float.class;
        if (type == short.class) return Short.class;
        if (type == byte.class) return Byte.class;
        return type; // boolean/char/void are rejected by the Number check
    }

    private record GaugeBinding(Object bean, Method method, TrackAsGauge annotation) {
    }
}
