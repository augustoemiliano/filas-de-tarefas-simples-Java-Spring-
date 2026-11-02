package com.portfolio.taskqueue.scheduler;

import com.portfolio.taskqueue.service.TaskProcessorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Dispara o ciclo de processamento da fila. Nome da classe evita colisão com o bean {@code taskScheduler}
 * que o Spring Boot registra para {@code @EnableScheduling}.
 *
 * <p>Pode ser desligado com {@code task.queue.scheduler-enabled=false} (usado nos testes).
 */
@Component
@ConditionalOnProperty(name = "task.queue.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class TaskQueuePollScheduler {

    private static final Logger log = LoggerFactory.getLogger(TaskQueuePollScheduler.class);

    private final TaskProcessorService taskProcessorService;

    public TaskQueuePollScheduler(TaskProcessorService taskProcessorService) {
        this.taskProcessorService = taskProcessorService;
    }

    @Scheduled(fixedDelayString = "${task.queue.scheduler-interval-ms:10000}")
    public void pollQueue() {
        try {
            taskProcessorService.runProcessingCycle();
        } catch (Exception e) {
            log.error("Erro ao executar ciclo do agendador de tarefas", e);
        }
    }
}
