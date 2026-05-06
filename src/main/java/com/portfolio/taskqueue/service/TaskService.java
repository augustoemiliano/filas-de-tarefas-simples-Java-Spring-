package com.portfolio.taskqueue.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskService {

    private final TaskRepository taskRepository;
    private final TaskMapper taskMapper;
    private final ObjectMapper objectMapper;

    public TaskService(TaskRepository taskRepository, TaskMapper taskMapper, ObjectMapper objectMapper) {
        this.taskRepository = taskRepository;
        this.taskMapper = taskMapper;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public TaskResponse create(CreateTaskRequest request) {
        TaskEntity entity = new TaskEntity();
        entity.setType(request.getType());
        entity.setPayload(serializePayload(request.getPayload()));
        entity.setStatus(TaskStatus.PENDING);
        entity.setAttempts(0);
        entity.setMaxAttempts(3);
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
        TaskEntity saved = taskRepository.save(entity);
        return taskMapper.toResponse(saved);
    }

    @Transactional
    public List<UUID> claimNextBatch(int limit) {
        List<TaskEntity> batch =
                taskRepository.findByStatusInOrderByCreatedAtAsc(
                        List.of(TaskStatus.PENDING, TaskStatus.RETRYING),
                        PageRequest.of(0, limit));
        List<UUID> ids = batch.stream().map(TaskEntity::getId).toList();
        for (TaskEntity task : batch) {
            task.setStatus(TaskStatus.PROCESSING);
            task.setAttempts(task.getAttempts() + 1);
        }
        taskRepository.saveAll(batch);
        return ids;
    }

    private String serializePayload(JsonNode payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Não foi possível serializar o payload.");
        }
    }
}
