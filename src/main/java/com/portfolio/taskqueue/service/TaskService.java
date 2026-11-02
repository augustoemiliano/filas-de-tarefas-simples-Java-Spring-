package com.portfolio.taskqueue.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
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
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskService {

    /** Status que o worker pode reservar. */
    static final List<TaskStatus> CLAIMABLE_STATUSES = List.of(TaskStatus.PENDING, TaskStatus.RETRYING);

    private static final Logger log = LoggerFactory.getLogger(TaskService.class);

    private final TaskRepository taskRepository;
    private final TaskMapper taskMapper;
    private final ObjectMapper objectMapper;
    private final TaskQueueProperties queueProperties;

    public TaskService(
            TaskRepository taskRepository,
            TaskMapper taskMapper,
            ObjectMapper objectMapper,
            TaskQueueProperties queueProperties) {
        this.taskRepository = taskRepository;
        this.taskMapper = taskMapper;
        this.objectMapper = objectMapper;
        this.queueProperties = queueProperties;
    }

    @Transactional
    public TaskResponse create(CreateTaskRequest request) {
        TaskEntity entity = new TaskEntity();
        entity.setType(request.getType());
        entity.setPayload(serializePayload(request.getPayload()));
        entity.setStatus(TaskStatus.PENDING);
        entity.setAttempts(0);
        entity.setMaxAttempts(queueProperties.maxAttempts());
        entity.setErrorMessage(null);
        entity.setProcessedAt(null);
        TaskEntity saved = taskRepository.save(entity);
        return taskMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<TaskResponse> findAll() {
        return taskRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(taskMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public TaskResponse findById(UUID id) {
        return taskRepository
                .findById(id)
                .map(taskMapper::toResponse)
                .orElseThrow(() -> new TaskNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public List<TaskResponse> findByStatus(TaskStatus status) {
        return taskRepository.findAllByStatusOrderByCreatedAtDesc(status).stream()
                .map(taskMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TaskResponse> findByType(TaskType type) {
        return taskRepository.findAllByTypeOrderByCreatedAtDesc(type).stream()
                .map(taskMapper::toResponse)
                .toList();
    }

    /**
     * Exclui a tarefa. Se o worker a reservar entre a leitura e o DELETE, o {@code @Version} da
     * entidade faz o DELETE falhar e o cliente recebe 409.
     */
    @Transactional
    public void delete(UUID id) {
        TaskEntity entity =
                taskRepository.findById(id).orElseThrow(() -> new TaskNotFoundException(id));
        if (entity.getStatus() == TaskStatus.PROCESSING) {
            throw new TaskConflictException(
                    "Não é possível excluir uma tarefa que está em processamento.");
        }
        taskRepository.delete(entity);
    }

    @Transactional
    public TaskResponse retry(UUID id) {
        TaskEntity entity =
                taskRepository.findById(id).orElseThrow(() -> new TaskNotFoundException(id));
        if (entity.getStatus() != TaskStatus.FAILED) {
            throw new TaskConflictException(
                    "Retry só é permitido para tarefas com status FAILED.");
        }
        if (entity.getAttempts() >= entity.getMaxAttempts()) {
            throw new TaskConflictException(
                    "Limite de tentativas atingido. Não é possível solicitar novo retry.");
        }
        entity.setStatus(TaskStatus.RETRYING);
        entity.setErrorMessage(null);
        TaskEntity saved = taskRepository.saveAndFlush(entity);
        return taskMapper.toResponse(saved);
    }

    /**
     * Reserva até {@code limit} tarefas PENDING/RETRYING, mudando-as para PROCESSING.
     *
     * <p>Cada reserva é um UPDATE condicional e atômico ({@code ... where status in (PENDING,
     * RETRYING)}) em transação própria. Assim, mesmo com várias threads ou várias instâncias da
     * aplicação lendo as mesmas candidatas, cada tarefa é entregue a um único worker.
     */
    public List<UUID> claimNextBatch(int limit) {
        List<UUID> candidates =
                taskRepository.findIdsByStatusIn(CLAIMABLE_STATUSES, PageRequest.of(0, limit));
        List<UUID> claimed = new ArrayList<>(candidates.size());
        for (UUID id : candidates) {
            try {
                if (taskRepository.claim(id, CLAIMABLE_STATUSES, TaskStatus.PROCESSING, Instant.now()) == 1) {
                    claimed.add(id);
                }
            } catch (DataAccessException e) {
                // Conflito de lock com outro worker: a tarefa fica para quem a pegou (ou para o próximo ciclo)
                log.debug("Não foi possível reservar a tarefa {}: {}", id, e.getMessage());
            }
        }
        return claimed;
    }

    /**
     * Recupera tarefas "presas" em PROCESSING (ex.: a aplicação caiu durante o processamento),
     * marcando-as como FAILED para que possam ser reprocessadas via retry.
     */
    public int failStuckTasks() {
        Instant now = Instant.now();
        Instant threshold = now.minusMillis(queueProperties.processingTimeoutMs());
        int recovered =
                taskRepository.failStuckTasks(
                        TaskStatus.PROCESSING,
                        TaskStatus.FAILED,
                        "Processamento interrompido: tempo limite excedido.",
                        threshold,
                        now);
        if (recovered > 0) {
            log.warn("{} tarefa(s) presa(s) em PROCESSING foram marcadas como FAILED", recovered);
        }
        return recovered;
    }

    private String serializePayload(JsonNode payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Não foi possível serializar o payload.");
        }
    }
}
