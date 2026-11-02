package com.portfolio.taskqueue.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.portfolio.taskqueue.enums.TaskType;
import com.portfolio.taskqueue.validation.JsonObjectPayload;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Dados para criar uma tarefa")
public class CreateTaskRequest {

    @Schema(description = "Tipo da tarefa", example = "SEND_EMAIL", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "O tipo da tarefa é obrigatório.")
    private TaskType type;

    @Schema(
            description = "Dados livres da tarefa (objeto JSON, até 10.000 caracteres)",
            example = "{\"to\": \"cliente@email.com\", \"subject\": \"Bem-vindo\"}",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "O payload da tarefa é obrigatório.")
    @JsonObjectPayload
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
