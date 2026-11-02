package com.portfolio.taskqueue.config;

import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Pool de threads usado pelo worker para processar em paralelo as tarefas de um lote.
 */
@Configuration
public class AsyncConfig {

    public static final String TASK_QUEUE_EXECUTOR = "taskQueueExecutor";

    @Bean(name = TASK_QUEUE_EXECUTOR)
    public ThreadPoolTaskExecutor taskQueueExecutor(TaskQueueProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.workerThreads());
        executor.setMaxPoolSize(properties.workerThreads());
        executor.setQueueCapacity(Math.max(properties.maxBatchSize(), 1));
        executor.setThreadNamePrefix("task-worker-");
        // Se o pool estiver cheio, a própria thread do agendador processa (nunca descarta tarefa)
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        // No desligamento, espera as tarefas em andamento terminarem
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }
}
