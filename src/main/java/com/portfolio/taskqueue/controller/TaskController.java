package com.portfolio.taskqueue.controller;

import com.portfolio.taskqueue.dto.ApiResponse;
import com.portfolio.taskqueue.dto.CreateTaskRequest;
import com.portfolio.taskqueue.dto.TaskResponse;
import com.portfolio.taskqueue.enums.TaskStatus;
import com.portfolio.taskqueue.enums.TaskType;
import com.portfolio.taskqueue.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tasks")
@Tag(name = "Tasks", description = "Criação, consulta e gestão de tarefas enfileiradas")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @PostMapping
    @Operation(summary = "Cria uma nova tarefa", description = "Persiste a tarefa com status PENDING para processamento posterior.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Tarefa criada"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "400",
                description = "Corpo malformado, tipo inválido ou campos obrigatórios ausentes")
    })
    public ResponseEntity<ApiResponse<TaskResponse>> create(@Valid @RequestBody CreateTaskRequest request) {
        TaskResponse created = taskService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    @GetMapping
    @Operation(summary = "Lista todas as tarefas (mais recentes primeiro)")
    public ResponseEntity<ApiResponse<List<TaskResponse>>> listAll() {
        return ResponseEntity.ok(ApiResponse.ok(taskService.findAll()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Busca tarefa por ID")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Tarefa encontrada"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "ID não é um UUID válido"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Tarefa não encontrada")
    })
    public ResponseEntity<ApiResponse<TaskResponse>> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(taskService.findById(id)));
    }

    @GetMapping("/status/{status}")
    @Operation(summary = "Lista tarefas por status")
    public ResponseEntity<ApiResponse<List<TaskResponse>>> listByStatus(@PathVariable TaskStatus status) {
        return ResponseEntity.ok(ApiResponse.ok(taskService.findByStatus(status)));
    }

    @GetMapping("/type/{type}")
    @Operation(summary = "Lista tarefas por tipo")
    public ResponseEntity<ApiResponse<List<TaskResponse>>> listByType(@PathVariable TaskType type) {
        return ResponseEntity.ok(ApiResponse.ok(taskService.findByType(type)));
    }

    @PostMapping("/{id}/retry")
    @Operation(
            summary = "Solicita reprocessamento manual",
            description = "Permitido apenas para tarefas FAILED com tentativas restantes. A tarefa volta à fila como RETRYING.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Tarefa marcada como RETRYING"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Tarefa não encontrada"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "409",
                description = "Tarefa não está FAILED ou não tem tentativas restantes")
    })
    public ResponseEntity<ApiResponse<TaskResponse>> retry(@PathVariable UUID id) {
        TaskResponse updated = taskService.retry(id);
        return ResponseEntity.ok(ApiResponse.ok(updated));
    }

    @DeleteMapping("/{id}")
    @Operation(
            summary = "Remove uma tarefa",
            description = "Não é permitido excluir tarefas em PROCESSING.")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204", description = "Tarefa removida"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Tarefa não encontrada"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "409",
                description = "Tarefa em PROCESSING (ou alterada concorrentemente)")
    })
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        taskService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
