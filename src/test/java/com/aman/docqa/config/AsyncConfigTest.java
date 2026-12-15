package com.aman.docqa.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

class AsyncConfigTest {

    @Test
    void rejectsMaxPoolSizeSmallerThanCorePoolSize() {
        var properties = new IngestionExecutorProperties();
        properties.setCorePoolSize(4);
        properties.setMaxPoolSize(2);

        assertThatThrownBy(() -> new AsyncConfig().ingestionTaskExecutor(properties))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void asyncExecutorRunsOnIngestionThreadPropagatesMdcAndRejectsWhenFull() throws Exception {
        try (var context = new AnnotationConfigApplicationContext()) {
            var properties = new IngestionExecutorProperties();
            properties.setCorePoolSize(1);
            properties.setMaxPoolSize(1);
            properties.setQueueCapacity(1);
            properties.setAwaitTerminationSeconds(5);

            context.registerBean(IngestionExecutorProperties.class, () -> properties);
            context.register(AsyncConfig.class, TestAsyncWorkerConfig.class);
            context.refresh();

            var executor = context.getBean(AsyncConfig.INGESTION_EXECUTOR, ThreadPoolTaskExecutor.class);
            assertThat(executor.getCorePoolSize()).isEqualTo(1);
            assertThat(executor.getMaxPoolSize()).isEqualTo(1);
            assertThat(executor.getQueueCapacity()).isEqualTo(1);

            var worker = context.getBean(BlockingAsyncWorker.class);
            var firstStarted = new CountDownLatch(1);
            var releaseWorkers = new CountDownLatch(1);
            var secondFinished = new CountDownLatch(1);
            var observedThread = new AtomicReference<String>();
            var observedReqId = new AtomicReference<String>();

            MDC.put("reqId", "req-async-123");
            try {
                // Task 1 occupies the single worker thread.
                worker.runBlocking(() -> {
                    observedThread.set(Thread.currentThread().getName());
                    observedReqId.set(MDC.get("reqId"));
                    firstStarted.countDown();
                    await(releaseWorkers);
                });
                assertThat(firstStarted.await(5, TimeUnit.SECONDS)).isTrue();

                // Task 2 fills the single queue slot.
                worker.runBlocking(secondFinished::countDown);

                // Task 3 must be rejected synchronously because pool and queue are full.
                assertThatThrownBy(() -> worker.runBlocking(() -> { }))
                        .isInstanceOf(TaskRejectedException.class);
            }
            finally {
                MDC.clear();
                releaseWorkers.countDown();
            }

            assertThat(secondFinished.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(observedThread.get()).startsWith("ingestion-");
            assertThat(observedReqId.get()).isEqualTo("req-async-123");
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for latch.");
            }
        }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    @Configuration
    static class TestAsyncWorkerConfig {

        @Bean
        BlockingAsyncWorker blockingAsyncWorker() {
            return new BlockingAsyncWorker();
        }
    }

    static class BlockingAsyncWorker {

        @Async(AsyncConfig.INGESTION_EXECUTOR)
        public void runBlocking(Runnable task) {
            task.run();
        }
    }
}
