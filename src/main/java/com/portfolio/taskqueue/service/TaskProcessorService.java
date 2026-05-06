package com.portfolio.taskqueue.service;

import com.portfolio.taskqueue.config.TaskQueueProperties;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class TaskProcessorService {

    private static final Logger log = LoggerFactory.getLogger(TaskProcessorService.class);

    private final TaskService taskService;
    private final TaskProcessingWorker taskProcessingWorker;
    private final TaskQueueProperties queueProperties;

    public TaskProcessorService(
            TaskService taskService,
            TaskProcessingWorker taskProcessingWorker,
            TaskQueueProperties queueProperties) {
        this.taskService = taskService;
        this.taskProcessingWorker = taskProcessingWorker;
        this.queueProperties = queueProperties;
    }

    public void runProcessingCycle() {
        int limit = queueProperties.maxBatchSize();
        List<UUID> claimed = taskService.claimNextBatch(limit);
        for (UUID id : claimed) {
            try {
                taskProcessingWorker.process(id);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("Processamento interrompido para a tarefa {}", id);
            } catch (Exception e) {
                log.error("Falha inesperada ao processar tarefa {}", id, e);
            }
        }
    }
}
