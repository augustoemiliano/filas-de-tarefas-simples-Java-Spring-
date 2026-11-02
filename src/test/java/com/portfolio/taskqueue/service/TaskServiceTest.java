package com.portfolio.taskqueue.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.portfolio.taskqueue.config.TaskQueueProperties;
import com.portfolio.taskqueue.dto.CreateTaskRequest;
import com.portfolio.taskqueue.dto.TaskResponse;
import com.portfolio.taskqueue.entity.TaskEntity;
import com.portfolio.taskqueue.enums.TaskStatus;
import com.portfolio.taskqueue.enums.TaskType;
import com.portfolio.taskqueue.exception.TaskConflictException;
import com.portfolio.taskqueue.exception.TaskNotFoundException;
import com.portfolio.taskqueue.mapper.TaskMapper;
import com.portfolio.taskqueue.repository.TaskRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    @Mock private TaskRepository taskRepository;

    private TaskService taskService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        TaskQueueProperties props = new TaskQueueProperties(1000, 5, 4, 1, 0, 0, 60_000, 0.5);
        taskService = new TaskService(taskRepository, new TaskMapper(objectMapper), objectMapper, props);
    }

    @Test
    void create_persisteTarefaPendingComMaxAttemptsConfigurado() throws Exception {
        when(taskRepository.save(any(TaskEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        CreateTaskRequest request = new CreateTaskRequest();
        request.setType(TaskType.SEND_EMAIL);
        request.setPayload(objectMapper.readTree("{\"to\":\"a@b.com\"}"));

        TaskResponse response = taskService.create(request);

        ArgumentCaptor<TaskEntity> captor = ArgumentCaptor.forClass(TaskEntity.class);
        verify(taskRepository).save(captor.capture());
        TaskEntity saved = captor.getValue();
        assertThat(saved.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(saved.getAttempts()).isZero();
        assertThat(saved.getMaxAttempts()).isEqualTo(4);
        assertThat(saved.getPayload()).isEqualTo("{\"to\":\"a@b.com\"}");
        assertThat(response.payload().get("to").asText()).isEqualTo("a@b.com");
    }

    @Test
    void findById_inexistente_lancaNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.findById(id)).isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    void retry_tarefaFailedComTentativasRestantes_marcaRetrying() {
        TaskEntity task = task(TaskStatus.FAILED, 1, 3);
        task.setErrorMessage("erro");
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));
        when(taskRepository.saveAndFlush(task)).thenReturn(task);

        TaskResponse response = taskService.retry(task.getId());

        assertThat(response.status()).isEqualTo(TaskStatus.RETRYING);
        assertThat(response.errorMessage()).isNull();
    }

    @Test
    void retry_tarefaQueNaoEstaFailed_lancaConflito() {
        TaskEntity task = task(TaskStatus.COMPLETED, 1, 3);
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));

        assertThatThrownBy(() -> taskService.retry(task.getId()))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("FAILED");
        verify(taskRepository, never()).saveAndFlush(any());
    }

    @Test
    void retry_semTentativasRestantes_lancaConflito() {
        TaskEntity task = task(TaskStatus.FAILED, 3, 3);
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));

        assertThatThrownBy(() -> taskService.retry(task.getId()))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("Limite de tentativas");
    }

    @Test
    void delete_tarefaEmProcessing_lancaConflito() {
        TaskEntity task = task(TaskStatus.PROCESSING, 1, 3);
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));

        assertThatThrownBy(() -> taskService.delete(task.getId())).isInstanceOf(TaskConflictException.class);
        verify(taskRepository, never()).delete(any());
    }

    @Test
    void delete_tarefaConcluida_remove() {
        TaskEntity task = task(TaskStatus.COMPLETED, 1, 3);
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));

        taskService.delete(task.getId());

        verify(taskRepository).delete(task);
    }

    @Test
    void claimNextBatch_retornaApenasTarefasEfetivamenteReservadas() {
        UUID livre = UUID.randomUUID();
        UUID pegaPorOutroWorker = UUID.randomUUID();
        UUID comLock = UUID.randomUUID();
        when(taskRepository.findIdsByStatusIn(eq(TaskService.CLAIMABLE_STATUSES), any(Pageable.class)))
                .thenReturn(List.of(livre, pegaPorOutroWorker, comLock));
        when(taskRepository.claim(eq(livre), any(), eq(TaskStatus.PROCESSING), any())).thenReturn(1);
        when(taskRepository.claim(eq(pegaPorOutroWorker), any(), eq(TaskStatus.PROCESSING), any())).thenReturn(0);
        when(taskRepository.claim(eq(comLock), any(), eq(TaskStatus.PROCESSING), any()))
                .thenThrow(new CannotAcquireLockException("lock"));

        assertThat(taskService.claimNextBatch(5)).containsExactly(livre);
    }

    private static TaskEntity task(TaskStatus status, int attempts, int maxAttempts) {
        TaskEntity task = new TaskEntity();
        task.setId(UUID.randomUUID());
        task.setType(TaskType.SYNC_DATA);
        task.setPayload("{}");
        task.setStatus(status);
        task.setAttempts(attempts);
        task.setMaxAttempts(maxAttempts);
        return task;
    }
}
