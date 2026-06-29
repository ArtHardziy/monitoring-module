package io.github.monitoring;

import io.github.monitoring.annotation.BusinessMetric;
import io.github.monitoring.annotation.Counted;
import io.github.monitoring.annotation.Measured;
import io.github.monitoring.annotation.TrackAsGauge;
import io.github.monitoring.autoconfigure.MonitoringAutoConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies that the declarative annotations register the expected meters and tags via the
 * AOP aspect and the gauge post-processor.
 */
class DeclarativeMetricsTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AopAutoConfiguration.class, MonitoringAutoConfiguration.class))
            .withBean(SimpleMeterRegistry.class)
            .withUserConfiguration(TestConfig.class);

    @Test
    void measuredRegistersTimerWithSuccessTags() {
        runner.run(ctx -> {
            ctx.getBean(SampleService.class).measuredOk();
            MeterRegistry registry = ctx.getBean(MeterRegistry.class);

            var timer = registry.find("sample_service.measured_ok").timer();
            assertThat(timer).isNotNull();
            assertThat(timer.count()).isEqualTo(1);
            assertThat(timer.getId().getTag("result")).isEqualTo("success");
            assertThat(timer.getId().getTag("exception")).isEqualTo("none");
        });
    }

    @Test
    void measuredHonoursExplicitNameAndRecordsFailureTags() {
        runner.run(ctx -> {
            assertThatThrownBy(() -> ctx.getBean(SampleService.class).measuredBoom())
                    .isInstanceOf(IllegalStateException.class);
            MeterRegistry registry = ctx.getBean(MeterRegistry.class);

            var timer = registry.find("custom.timer").timer();
            assertThat(timer).isNotNull();
            assertThat(timer.getId().getTag("result")).isEqualTo("failure");
            assertThat(timer.getId().getTag("exception")).isEqualTo("IllegalStateException");
        });
    }

    @Test
    void countedIncrementsCounter() {
        runner.run(ctx -> {
            SampleService service = ctx.getBean(SampleService.class);
            service.counted();
            service.counted();
            MeterRegistry registry = ctx.getBean(MeterRegistry.class);

            var counter = registry.find("sample_service.counted").counter();
            assertThat(counter).isNotNull();
            assertThat(counter.count()).isEqualTo(2.0d);
        });
    }

    @Test
    void businessMetricRecordsValueFromSpelWithTags() {
        runner.run(ctx -> {
            ctx.getBean(SampleService.class).placeOrder(149.90d, "USD");
            MeterRegistry registry = ctx.getBean(MeterRegistry.class);

            var summary = registry.find("orders.amount").tag("currency", "USD").summary();
            assertThat(summary).isNotNull();
            assertThat(summary.count()).isEqualTo(1);
            assertThat(summary.totalAmount()).isEqualTo(149.90d);
        });
    }

    @Test
    void repeatedBusinessMetricsRecordSeveralValuesFromOneMethod() {
        runner.run(ctx -> {
            ctx.getBean(SampleService.class).handleTask();
            MeterRegistry registry = ctx.getBean(MeterRegistry.class);

            assertThat(registry.find("tasks.entities.created").counter().count()).isEqualTo(20.0d);
            assertThat(registry.find("tasks.entities.updated").counter().count()).isEqualTo(5.0d);
        });
    }

    @Test
    void trackAsGaugeReflectsBeanState() {
        runner.run(ctx -> {
            MeterRegistry registry = ctx.getBean(MeterRegistry.class);
            var gauge = registry.find("sample.queue.depth").gauge();
            assertThat(gauge).isNotNull();
            assertThat(gauge.value()).isEqualTo(7.0d);
        });
    }

    @Configuration
    static class TestConfig {
        @Bean
        SampleService sampleService() {
            return new SampleService();
        }
    }

    static class SampleService {

        @Measured
        public String measuredOk() {
            return "ok";
        }

        @Measured("custom.timer")
        public void measuredBoom() {
            throw new IllegalStateException("boom");
        }

        @Counted
        public void counted() {
        }

        @BusinessMetric(name = "orders.amount", value = "#amount", tags = {"currency", "#currency"})
        public double placeOrder(double amount, String currency) {
            return amount;
        }

        @BusinessMetric(name = "tasks.entities.created", value = "#result[0]",
                type = BusinessMetric.MetricType.COUNTER)
        @BusinessMetric(name = "tasks.entities.updated", value = "#result[1]",
                type = BusinessMetric.MetricType.COUNTER)
        public int[] handleTask() {
            return new int[] {20, 5};
        }

        @TrackAsGauge("sample.queue.depth")
        public int depth() {
            return 7;
        }
    }
}
