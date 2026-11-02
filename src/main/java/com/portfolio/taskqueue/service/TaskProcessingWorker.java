package com.portfolio.taskqueue.service;

import com.portfolio.taskqueue.config.TaskQueueProperties;
import com.portfolio.taskqueue.entity.TaskEntity;
import com.portfolio.taskqueue.enums.TaskStatus;
import com.portfolio.taskqueue.repository.TaskRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Simula a execução de uma tarefa já reservada (PROCESSING).
 *
 * <p>A espera simulada acontece fora de transação, para não segurar conexão do pool nem locks no
 * banco durante segundos. A finalização é um UPDATE condicional ({@code where status =
 * PROCESSING}), então uma tarefa recuperada por timeout ou excluída no meio do caminho não é
 * sobrescrita.
 */
@Service
public class TaskProcessingWorker {

    static final String SIMULATED_FAILURE_MESSAGE = "Falha simulada no processamento da tarefa.";

    private static final Logger log = LoggerFactory.getLogger(TaskProcessingWorker.class);

    private final TaskRepository taskRepository;
    private final TaskQueueProperties queueProperties;

    public TaskProcessingWorker(TaskRepository taskRepository, TaskQueueProperties queueProperties) {
        this.taskRepository = taskRepository;
        this.queueProperties = queueProperties;
    }

    public void process(UUID id) throws InterruptedException {
        Optional<TaskEntity> found = taskRepository.findById(id);
        if (found.isEmpty() || found.get().getStatus() != TaskStatus.PROCESSING) {
            log.warn("Tarefa {} não está mais em PROCESSING; processamento ignorado", id);
            return;
        }
        TaskEntity task = found.get();

        long delayMs = randomDelayMs();
        Thread.sleep(delayMs);
        boolean success = ThreadLocalRandom.current().nextDouble() < queueProperties.successProbability();

        TaskStatus finalStatus = success ? TaskStatus.COMPLETED : TaskStatus.FAILED;
        String error = success ? null : SIMULATED_FAILURE_MESSAGE;
        int updated = taskRepository.finish(id, TaskStatus.PROCESSING, finalStatus, error, Instant.now());

        if (updated == 0) {
            log.warn("Tarefa {} mudou de estado durante o processamento; resultado descartado", id);
        } else if (success) {
            log.info(
                    "Tarefa concluída com sucesso (id={}, type={}, attempt={}, durationMs={})",
                    id, task.getType(), task.getAttempts(), delayMs);
        } else {
            log.warn(
                    "Tarefa falhou na simulação (id={}, type={}, attempt={}/{}, durationMs={})",
                    id, task.getType(), task.getAttempts(), task.getMaxAttempts(), delayMs);
        }
    }

    private long randomDelayMs() {
        long min = queueProperties.processingDelayMinMs();
        long max = queueProperties.processingDelayMaxMs();
        if (max <= min) {
            return min;
        }
        return ThreadLocalRandom.current().nextLong(min, max + 1);
    }
}
