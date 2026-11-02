package com.portfolio.taskqueue.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.portfolio.taskqueue.config.TaskQueueProperties;
import com.portfolio.taskqueue.entity.TaskEntity;
import com.portfolio.taskqueue.enums.TaskStatus;
import com.portfolio.taskqueue.enums.TaskType;
import com.portfolio.taskqueue.repository.TaskRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskProcessingWorkerTest {

    @Mock private TaskRepository taskRepository;

    private final UUID id = UUID.randomUUID();

    @Test
    void process_comSucesso_finalizaComoCompleted() throws Exception {
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(TaskStatus.PROCESSING)));
        when(taskRepository.finish(eq(id), any(), any(), any(), any())).thenReturn(1);

        worker(1.0).process(id);

        verify(taskRepository).finish(eq(id), eq(TaskStatus.PROCESSING), eq(TaskStatus.COMPLETED), isNull(), any());
    }

    @Test
    void process_comFalha_finalizaComoFailedComMensagem() throws Exception {
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(TaskStatus.PROCESSING)));
        when(taskRepository.finish(eq(id), any(), any(), any(), any())).thenReturn(1);

        worker(0.0).process(id);

        verify(taskRepository)
                .finish(
                        eq(id),
                        eq(TaskStatus.PROCESSING),
                        eq(TaskStatus.FAILED),
                        eq(TaskProcessingWorker.SIMULATED_FAILURE_MESSAGE),
                        any());
    }

    @Test
    void process_tarefaQueNaoEstaEmProcessing_eIgnorada() throws Exception {
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(TaskStatus.COMPLETED)));

        worker(1.0).process(id);

        verify(taskRepository, never()).finish(any(), any(), any(), any(), any());
    }

    @Test
    void process_tarefaExcluida_eIgnorada() throws Exception {
        when(taskRepository.findById(id)).thenReturn(Optional.empty());

        worker(1.0).process(id);

        verify(taskRepository, never()).finish(any(), any(), any(), any(), any());
    }

    @Test
    void process_tarefaAlteradaDuranteProcessamento_naoLancaErro() throws Exception {
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(TaskStatus.PROCESSING)));
        when(taskRepository.finish(eq(id), any(), any(), any(), any())).thenReturn(0);

        worker(1.0).process(id);
    }

    private TaskProcessingWorker worker(double successProbability) {
        return new TaskProcessingWorker(
                taskRepository, new TaskQueueProperties(1000, 5, 3, 1, 0, 0, 60_000, successProbability));
    }

    private TaskEntity task(TaskStatus status) {
        TaskEntity task = new TaskEntity();
        task.setId(id);
        task.setType(TaskType.GENERATE_REPORT);
        task.setStatus(status);
        task.setAttempts(1);
        task.setMaxAttempts(3);
        return task;
    }
}
