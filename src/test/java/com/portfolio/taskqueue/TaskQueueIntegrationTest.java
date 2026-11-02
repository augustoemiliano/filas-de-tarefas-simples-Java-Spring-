package com.portfolio.taskqueue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.portfolio.taskqueue.entity.TaskEntity;
import com.portfolio.taskqueue.enums.TaskStatus;
import com.portfolio.taskqueue.enums.TaskType;
import com.portfolio.taskqueue.repository.TaskRepository;
import com.portfolio.taskqueue.service.TaskProcessorService;
import com.portfolio.taskqueue.service.TaskService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** Sobe o contexto completo com H2 (profile test) e exercita API + fila de ponta a ponta. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TaskQueueIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private TaskRepository taskRepository;
    @Autowired private TaskService taskService;
    @Autowired private TaskProcessorService taskProcessorService;

    @BeforeEach
    void cleanDatabase() {
        taskRepository.deleteAll();
    }

    @Test
    void fluxoCompleto_criaProcessaEConclui() throws Exception {
        UUID id = createTask("{\"type\":\"GENERATE_REPORT\",\"payload\":{\"month\":\"2026-10\"}}");

        mockMvc.perform(get("/api/tasks/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.attempts").value(0))
                .andExpect(jsonPath("$.data.payload.month").value("2026-10"));

        assertThat(taskProcessorService.runProcessingCycle()).isEqualTo(1);

        mockMvc.perform(get("/api/tasks/{id}", id))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.attempts").value(1))
                .andExpect(jsonPath("$.data.processedAt").isNotEmpty());

        mockMvc.perform(get("/api/tasks/status/COMPLETED")).andExpect(jsonPath("$.data.length()").value(1));
        mockMvc.perform(get("/api/tasks/type/GENERATE_REPORT")).andExpect(jsonPath("$.data.length()").value(1));
        mockMvc.perform(get("/api/tasks/type/SEND_EMAIL")).andExpect(jsonPath("$.data.length()").value(0));

        mockMvc.perform(post("/api/tasks/{id}/retry", id)).andExpect(status().isConflict());
        mockMvc.perform(delete("/api/tasks/{id}", id)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/tasks/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void ciclo_respeitaTamanhoMaximoDoLote() throws Exception {
        for (int i = 0; i < 7; i++) {
            createTask("{\"type\":\"SYNC_DATA\",\"payload\":{\"i\":" + i + "}}");
        }

        assertThat(taskProcessorService.runProcessingCycle()).isEqualTo(5);
        assertThat(taskProcessorService.runProcessingCycle()).isEqualTo(2);
        assertThat(taskProcessorService.runProcessingCycle()).isZero();
        assertThat(taskRepository.findAllByStatusOrderByCreatedAtDesc(TaskStatus.COMPLETED)).hasSize(7);
    }

    @Test
    void reservaConcorrente_cadaTarefaEhEntregueAUmUnicoWorker() throws Exception {
        int total = 40;
        for (int i = 0; i < total; i++) {
            taskRepository.save(newTask(TaskStatus.PENDING));
        }
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<List<UUID>>> results = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            Callable<List<UUID>> claimAll =
                    () -> {
                        start.await();
                        List<UUID> mine = new ArrayList<>();
                        List<UUID> batch;
                        while (!(batch = taskService.claimNextBatch(total)).isEmpty()) {
                            mine.addAll(batch);
                        }
                        return mine;
                    };
            results.add(pool.submit(claimAll));
        }
        start.countDown();

        List<UUID> all = new ArrayList<>();
        for (Future<List<UUID>> f : results) {
            all.addAll(f.get());
        }
        pool.shutdown();

        Set<UUID> unique = new HashSet<>(all);
        assertThat(all).as("nenhuma tarefa reservada duas vezes").hasSameSizeAs(unique);
        assertThat(unique).hasSize(total);
        assertThat(taskRepository.findAll())
                .allSatisfy(
                        task -> {
                            assertThat(task.getStatus()).isEqualTo(TaskStatus.PROCESSING);
                            assertThat(task.getAttempts()).isEqualTo(1);
                        });
    }

    @Test
    void tarefaPresaEmProcessing_eMarcadaComoFailedEPodeSerReprocessada() throws Exception {
        TaskEntity task = taskRepository.save(newTask(TaskStatus.PENDING));
        taskService.claimNextBatch(1);

        // Simula app que caiu: ninguém finalizou a tarefa e o tempo limite já passou
        int recovered =
                taskRepository.failStuckTasks(
                        TaskStatus.PROCESSING,
                        TaskStatus.FAILED,
                        "timeout",
                        Instant.now().plusSeconds(1),
                        Instant.now());

        assertThat(recovered).isEqualTo(1);
        TaskEntity reloaded = taskRepository.findById(task.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(TaskStatus.FAILED);
        assertThat(reloaded.getErrorMessage()).isEqualTo("timeout");

        mockMvc.perform(post("/api/tasks/{id}/retry", task.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RETRYING"));
        taskProcessorService.runProcessingCycle();
        assertThat(taskRepository.findById(task.getId()).orElseThrow().getStatus()).isEqualTo(TaskStatus.COMPLETED);
    }

    @Test
    void tarefaRecente_emProcessing_naoEhRecuperadaPorTimeout() {
        taskRepository.save(newTask(TaskStatus.PENDING));
        taskService.claimNextBatch(1);

        assertThat(taskService.failStuckTasks()).isZero();
    }

    @Test
    void excluirComLeituraDesatualizada_falhaPorVersao() {
        TaskEntity stale = taskRepository.save(newTask(TaskStatus.PENDING));
        // O worker reserva a tarefa depois que "stale" foi lido
        assertThat(taskService.claimNextBatch(1)).containsExactly(stale.getId());

        assertThatThrownBy(() -> taskRepository.delete(stale))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
        assertThat(taskRepository.findById(stale.getId())).isPresent();
    }

    @Test
    void excluirTarefaEmProcessing_retorna409() throws Exception {
        UUID id = createTask("{\"type\":\"PROCESS_FILE\",\"payload\":{\"file\":\"a.csv\"}}");
        taskService.claimNextBatch(1);

        mockMvc.perform(delete("/api/tasks/{id}", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFLICT"));
    }

    @Test
    void documentacaoOpenApi_estaDisponivel() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Simple Task Queue API"))
                .andExpect(jsonPath("$.paths['/api/tasks']").exists())
                .andExpect(jsonPath("$.paths['/api/tasks/{id}/retry']").exists());
    }

    private UUID createTask(String json) throws Exception {
        String body =
                mockMvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON).content(json))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode node = objectMapper.readTree(body);
        return UUID.fromString(node.at("/data/id").asText());
    }

    private static TaskEntity newTask(TaskStatus status) {
        TaskEntity task = new TaskEntity();
        task.setType(TaskType.SEND_EMAIL);
        task.setPayload("{}");
        task.setStatus(status);
        task.setAttempts(0);
        task.setMaxAttempts(3);
        return task;
    }
}
