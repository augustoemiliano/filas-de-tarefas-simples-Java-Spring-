package com.portfolio.taskqueue.service;

import com.portfolio.taskqueue.config.AsyncConfig;
import com.portfolio.taskqueue.config.TaskQueueProperties;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/** Orquestra um ciclo da fila: recupera tarefas presas, reserva um lote e processa em paralelo. */
@Service
public class TaskProcessorService {

    private static final Logger log = LoggerFactory.getLogger(TaskProcessorService.class);

    private final TaskService taskService;
    private final TaskProcessingWorker taskProcessingWorker;
    private final TaskQueueProperties queueProperties;
    private final Executor executor;

    public TaskProcessorService(
            TaskService taskService,
            TaskProcessingWorker taskProcessingWorker,
            TaskQueueProperties queueProperties,
            @Qualifier(AsyncConfig.TASK_QUEUE_EXECUTOR) Executor executor) {
        this.taskService = taskService;
        this.taskProcessingWorker = taskProcessingWorker;
        this.queueProperties = queueProperties;
        this.executor = executor;
    }

    /**
     * Executa um ciclo completo e só retorna quando todas as tarefas do lote terminarem, o que
     * mantém a semântica de {@code fixedDelay} do agendador (ciclos nunca se sobrepõem).
     *
     * @return quantidade de tarefas reservadas neste ciclo
     */
    public int runProcessingCycle() {
        taskService.failStuckTasks();
        List<UUID> claimed = taskService.claimNextBatch(queueProperties.maxBatchSize());
        if (claimed.isEmpty()) {
            return 0;
        }
        log.info("Lote reservado: {} tarefa(s)", claimed.size());
        CompletableFuture<?>[] futures =
                claimed.stream()
                        .map(id -> CompletableFuture.runAsync(() -> processSafely(id), executor))
                        .toArray(CompletableFuture[]::new);
        CompletableFuture.allOf(futures).join();
        return claimed.size();
    }

    private void processSafely(UUID id) {
        try {
            taskProcessingWorker.process(id);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Processamento interrompido para a tarefa {}", id);
        } catch (Exception e) {
            // A tarefa continua em PROCESSING e será recuperada por timeout (failStuckTasks)
            log.error("Falha inesperada ao processar tarefa {}", id, e);
        }
    }
}
