package com.portfolio.taskqueue.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.portfolio.taskqueue.dto.CreateTaskRequest;
import com.portfolio.taskqueue.dto.TaskResponse;
import com.portfolio.taskqueue.enums.TaskStatus;
import com.portfolio.taskqueue.enums.TaskType;
import com.portfolio.taskqueue.exception.TaskConflictException;
import com.portfolio.taskqueue.exception.TaskNotFoundException;
import com.portfolio.taskqueue.service.TaskService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(TaskController.class)
class TaskControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockBean private TaskService taskService;

    @Test
    void create_valido_retorna201ComPayloadComoObjeto() throws Exception {
        TaskResponse response = response(UUID.randomUUID(), TaskStatus.PENDING);
        when(taskService.create(any(CreateTaskRequest.class))).thenReturn(response);

        mockMvc.perform(
                        post("/api/tasks")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"type\":\"SEND_EMAIL\",\"payload\":{\"to\":\"a@b.com\"}}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.payload.to").value("a@b.com"));
    }

    @Test
    void create_semCampos_retorna400ComDetalhes() throws Exception {
        mockMvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details", hasSize(2)));
        verifyNoInteractions(taskService);
    }

    @Test
    void create_payloadNulo_retorna400() throws Exception {
        mockMvc.perform(
                        post("/api/tasks")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"type\":\"SEND_EMAIL\",\"payload\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("payload"));
    }

    @Test
    void create_payloadNaoObjeto_retorna400() throws Exception {
        mockMvc.perform(
                        post("/api/tasks")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"type\":\"SEND_EMAIL\",\"payload\":\"texto\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message").value("O payload deve ser um objeto JSON."));
    }

    @Test
    void create_payloadGrandeDemais_retorna400() throws Exception {
        String big = "x".repeat(10_001);
        mockMvc.perform(
                        post("/api/tasks")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        java.util.Map.of("type", "SEND_EMAIL", "payload", java.util.Map.of("data", big)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message", containsString("tamanho máximo")));
    }

    @Test
    void create_tipoInvalido_retorna400ListandoValoresAceitos() throws Exception {
        mockMvc.perform(
                        post("/api/tasks")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"type\":\"FAZER_CAFE\",\"payload\":{}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("type"))
                .andExpect(jsonPath("$.error.details[0].message", containsString("SEND_EMAIL")));
    }

    @Test
    void create_jsonMalformado_retorna400() throws Exception {
        mockMvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON).content("{nao-e-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("BAD_REQUEST"));
    }

    @Test
    void create_contentTypeNaoSuportado_retorna415() throws Exception {
        mockMvc.perform(post("/api/tasks").contentType(MediaType.TEXT_PLAIN).content("oi"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.error.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void getById_inexistente_retorna404() throws Exception {
        UUID id = UUID.randomUUID();
        when(taskService.findById(id)).thenThrow(new TaskNotFoundException(id));

        mockMvc.perform(get("/api/tasks/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    @Test
    void getById_idInvalido_retorna400() throws Exception {
        mockMvc.perform(get("/api/tasks/nao-e-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("id"));
    }

    @Test
    void listByStatus_statusInvalido_retorna400() throws Exception {
        mockMvc.perform(get("/api/tasks/status/QUALQUER"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].message", containsString("PENDING")));
    }

    @Test
    void listByStatus_retornaLista() throws Exception {
        when(taskService.findByStatus(TaskStatus.FAILED))
                .thenReturn(List.of(response(UUID.randomUUID(), TaskStatus.FAILED)));

        mockMvc.perform(get("/api/tasks/status/FAILED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].status").value("FAILED"));
    }

    @Test
    void retry_conflito_retorna409() throws Exception {
        UUID id = UUID.randomUUID();
        when(taskService.retry(id)).thenThrow(new TaskConflictException("Retry só é permitido para tarefas com status FAILED."));

        mockMvc.perform(post("/api/tasks/{id}/retry", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFLICT"));
    }

    @Test
    void delete_sucesso_retorna204() throws Exception {
        mockMvc.perform(delete("/api/tasks/{id}", UUID.randomUUID())).andExpect(status().isNoContent());
    }

    @Test
    void delete_alteradaConcorrentemente_retorna409() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ObjectOptimisticLockingFailureException("TaskEntity", id)).when(taskService).delete(id);

        mockMvc.perform(delete("/api/tasks/{id}", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFLICT"));
    }

    @Test
    void rotaInexistente_retorna404NoFormatoPadrao() throws Exception {
        mockMvc.perform(get("/api/nao-existe"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void metodoNaoSuportado_retorna405() throws Exception {
        mockMvc.perform(put("/api/tasks"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void erroInesperado_retorna500SemDetalhesInternos() throws Exception {
        when(taskService.findAll()).thenThrow(new IllegalStateException("detalhe interno sensível"));

        mockMvc.perform(get("/api/tasks"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.error.message", org.hamcrest.Matchers.not(containsString("sensível"))));
    }

    private TaskResponse response(UUID id, TaskStatus status) throws Exception {
        Instant now = Instant.now();
        return new TaskResponse(
                id,
                TaskType.SEND_EMAIL,
                objectMapper.readTree("{\"to\":\"a@b.com\"}"),
                status,
                0,
                3,
                null,
                now,
                now,
                null);
    }
}
