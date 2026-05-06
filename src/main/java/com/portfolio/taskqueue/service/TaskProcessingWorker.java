package com.portfolio.taskqueue.service;

import com.portfolio.taskqueue.config.TaskQueueProperties;
import com.portfolio.taskqueue.entity.TaskEntity;
import com.portfolio.taskqueue.enums.TaskStatus;
import com.portfolio.taskqueue.enums.TaskType;
import com.portfolio.taskqueue.repository.TaskRepository;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskProcessingWorker {

    private static final Logger log = LoggerFactory.getLogger(TaskProcessingWorker.class);

    private final TaskRepository taskRepository;
    private final TaskQueueProperties queueProperties;

    public TaskProcessingWorker(TaskRepository taskRepository, TaskQueueProperties queueProperties) {
        this.taskRepository = taskRepository;
        this.queueProperties = queueProperties;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void process(UUID id) throws InterruptedException {
        TaskEntity task =
                taskRepository
                        .findById(id)
                        .orElseThrow(() -> new IllegalStateException("Tarefa não encontrada: " + id));
        if (task.getStatus() != TaskStatus.PROCESSING) {
            return;
        }
        long delayMs = randomDelayMs();
        Thread.sleep(delayMs);
        boolean success =
                ThreadLocalRandom.current().nextDouble() < queueProperties.successProbability();
        Instant now = Instant.now();
        TaskType type = task.getType();
        if (success) {
            task.setStatus(TaskStatus.COMPLETED);
            task.setProcessedAt(now);
            task.setErrorMessage(null);
            log.info(
                    "Tarefa concluída com sucesso (id={}, type={}, durationMs={})",
                    id,
                    type,
                    delayMs);
        } else {
            task.setStatus(TaskStatus.FAILED);
            task.setProcessedAt(now);
            task.setErrorMessage("Falha simulada no processamento da tarefa.");
            log.warn(
                    "Tarefa falhou na simulação (id={}, type={}, attempts={}, durationMs={})",
                    id,
                    type,
                    task.getAttempts(),
                    delayMs);
        }
        taskRepository.save(task);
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
