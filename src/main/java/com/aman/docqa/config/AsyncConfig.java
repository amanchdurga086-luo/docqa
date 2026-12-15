package com.aman.docqa.config;

import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;

import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Configures the bounded async executor used for background document ingestion.
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    public static final String INGESTION_EXECUTOR = "ingestionTaskExecutor";

    @Bean(name = INGESTION_EXECUTOR)
    public ThreadPoolTaskExecutor ingestionTaskExecutor(IngestionExecutorProperties properties) {
        if (properties.getMaxPoolSize() < properties.getCorePoolSize()) {
            throw new IllegalArgumentException("Ingestion executor maxPoolSize must be >= corePoolSize.");
        }

        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.getCorePoolSize());
        executor.setMaxPoolSize(properties.getMaxPoolSize());
        executor.setQueueCapacity(properties.getQueueCapacity());
        executor.setThreadNamePrefix("ingestion-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(properties.getAwaitTerminationSeconds());
        executor.setTaskDecorator(mdcPropagatingDecorator());
        executor.initialize();
        return executor;
    }

    private TaskDecorator mdcPropagatingDecorator() {
        return runnable -> {
            Map<String, String> callerContext = MDC.getCopyOfContextMap();
            return () -> {
                Map<String, String> previousContext = MDC.getCopyOfContextMap();
                try {
                    if (callerContext != null) {
                        MDC.setContextMap(callerContext);
                    }
                    else {
                        MDC.clear();
                    }
                    runnable.run();
                }
                finally {
                    if (previousContext != null) {
                        MDC.setContextMap(previousContext);
                    }
                    else {
                        MDC.clear();
                    }
                }
            };
        };
    }
}
