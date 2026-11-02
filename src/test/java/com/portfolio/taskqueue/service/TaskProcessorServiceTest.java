package com.portfolio.taskqueue.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.portfolio.taskqueue.config.TaskQueueProperties;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskProcessorServiceTest {

    @Mock private TaskService taskService;
    @Mock private TaskProcessingWorker worker;

    private TaskProcessorService processor;

    @BeforeEach
    void setUp() {
        TaskQueueProperties props = new TaskQueueProperties(1000, 2, 3, 1, 0, 0, 60_000, 1.0);
        // Executor síncrono: o teste fica determinístico
        processor = new TaskProcessorService(taskService, worker, props, Runnable::run);
    }

    @Test
    void ciclo_recuperaPresasAntesDeReservarEProcessaCadaTarefa() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        when(taskService.claimNextBatch(2)).thenReturn(List.of(a, b));

        assertThat(processor.runProcessingCycle()).isEqualTo(2);

        InOrder order = inOrder(taskService, worker);
        order.verify(taskService).failStuckTasks();
        order.verify(taskService).claimNextBatch(2);
        verify(worker).process(a);
        verify(worker).process(b);
    }

    @Test
    void ciclo_semTarefas_naoChamaWorker() {
        when(taskService.claimNextBatch(2)).thenReturn(List.of());

        assertThat(processor.runProcessingCycle()).isZero();

        verifyNoInteractions(worker);
    }

    @Test
    void ciclo_falhaEmUmaTarefaNaoInterrompeAsOutras() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        when(taskService.claimNextBatch(2)).thenReturn(List.of(a, b));
        doThrow(new IllegalStateException("boom")).when(worker).process(a);

        processor.runProcessingCycle();

        verify(worker).process(b);
    }
}
