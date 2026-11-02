package com.portfolio.taskqueue;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.portfolio.taskqueue.repository.TaskRepository;
import com.portfolio.taskqueue.service.TaskProcessorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** Com probabilidade de sucesso 0, verifica o ciclo FAILED → retry → ... até esgotar as tentativas. */
@SpringBootTest(properties = "task.queue.success-probability=0.0")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TaskRetryLifecycleIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private TaskRepository taskRepository;
    @Autowired private TaskProcessorService taskProcessorService;

    @BeforeEach
    void cleanDatabase() {
        taskRepository.deleteAll();
    }

    @Test
    void falhaERetryAteEsgotarTentativas() throws Exception {
        String body =
                mockMvc.perform(
                                post("/api/tasks")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"type\":\"SEND_EMAIL\",\"payload\":{\"to\":\"a@b.com\"}}"))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String id = objectMapper.readTree(body).at("/data/id").asText();

        for (int attempt = 1; attempt <= 3; attempt++) {
            taskProcessorService.runProcessingCycle();
            mockMvc.perform(get("/api/tasks/{id}", id))
                    .andExpect(jsonPath("$.data.status").value("FAILED"))
                    .andExpect(jsonPath("$.data.attempts").value(attempt))
                    .andExpect(jsonPath("$.data.errorMessage").value("Falha simulada no processamento da tarefa."));

            if (attempt < 3) {
                mockMvc.perform(post("/api/tasks/{id}/retry", id))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.status").value("RETRYING"))
                        .andExpect(jsonPath("$.data.errorMessage").doesNotExist());
            }
        }

        mockMvc.perform(post("/api/tasks/{id}/retry", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("Limite de tentativas")));
    }
}
