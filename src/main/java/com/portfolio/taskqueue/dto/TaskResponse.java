package com.portfolio.taskqueue.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.portfolio.taskqueue.enums.TaskStatus;
import com.portfolio.taskqueue.enums.TaskType;
import java.time.Instant;
import java.util.UUID;

public record TaskResponse(
        UUID id,
        TaskType type,
        JsonNode payload,
        TaskStatus status,
        int attempts,
        int maxAttempts,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt,
        Instant processedAt
) {}
