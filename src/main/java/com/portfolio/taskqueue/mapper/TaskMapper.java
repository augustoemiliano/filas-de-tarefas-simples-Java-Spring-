package com.portfolio.taskqueue.mapper;

import com.portfolio.taskqueue.dto.TaskResponse;
import com.portfolio.taskqueue.entity.TaskEntity;
import org.springframework.stereotype.Component;

@Component
public class TaskMapper {

    public TaskResponse toResponse(TaskEntity entity) {
        return new TaskResponse(
                entity.getId(),
                entity.getType(),
                entity.getPayload(),
                entity.getStatus(),
                entity.getAttempts(),
                entity.getMaxAttempts(),
                entity.getErrorMessage(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getProcessedAt());
    }
}
