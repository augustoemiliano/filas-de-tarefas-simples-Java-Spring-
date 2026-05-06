package com.portfolio.taskqueue.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.portfolio.taskqueue.enums.TaskType;
import jakarta.validation.constraints.NotNull;

public class CreateTaskRequest {

    @NotNull(message = "O tipo da tarefa é obrigatório.")
    private TaskType type;

    @NotNull(message = "O payload da tarefa é obrigatório.")
    private JsonNode payload;

    public TaskType getType() {
        return type;
    }

    public void setType(TaskType type) {
        this.type = type;
    }

    public JsonNode getPayload() {
        return payload;
    }

    public void setPayload(JsonNode payload) {
        this.payload = payload;
    }
}
