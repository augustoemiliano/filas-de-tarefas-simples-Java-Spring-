# Fila de tarefas simples (Java & Spring Boot)

[![CI](https://github.com/augustoemiliano/filas-de-tarefas-simples-Java-Spring-/actions/workflows/ci.yml/badge.svg)](https://github.com/augustoemiliano/filas-de-tarefas-simples-Java-Spring-/actions/workflows/ci.yml)

API REST de **fila de tarefas** com persistência em **PostgreSQL** e **processamento simulado em background**. Um cliente cria tarefas (enviar e-mail, gerar relatório etc.), um worker agendado as retira da fila, "executa" cada uma (espera de alguns segundos com sucesso ou falha aleatória) e grava o resultado. Tarefas que falharam podem ser reprocessadas até um limite de tentativas.

Nada é executado de verdade (nenhum e-mail é enviado): o objetivo é demonstrar o padrão de fila com banco relacional, a concorrência entre workers, a validação, o tratamento de erros e a documentação da API.

**Destaques**

- Código em camadas (controller → service → repository), DTOs na API e entidades só na persistência.
- Reserva de tarefas **segura para concorrência**: cada tarefa é entregue a um único worker, mesmo com várias threads ou várias instâncias da aplicação.
- Recuperação de tarefas "presas" em `PROCESSING` (por exemplo, quando a aplicação cai no meio do processamento).
- Validação com Bean Validation e **tratamento global de erros** com resposta padronizada.
- Documentação **OpenAPI/Swagger**.
- **Docker Compose** sobe banco + aplicação containerizada.
- Testes unitários e de integração e CI no GitHub Actions.
- Painel web simples em `/` para testar a API sem Postman.

---

## Sumário

1. [Stack](#stack)
2. [Arquitetura em camadas](#arquitetura-em-camadas)
3. [Ciclo de vida da tarefa](#ciclo-de-vida-da-tarefa)
4. [Como rodar](#como-rodar)
5. [Endpoints](#endpoints)
6. [Formato de resposta e erros](#formato-de-resposta-e-erros)
7. [Configuração](#configuração)
8. [Testes e CI](#testes-e-ci)
9. [Estrutura de pastas](#estrutura-de-pastas)
10. [Limitações e próximos passos](#limitações-e-próximos-passos)

---

## Stack

| Camada | Tecnologia |
|--------|------------|
| Linguagem | Java 21 |
| Framework | Spring Boot 3.3 (Web, Data JPA, Validation, Scheduling) |
| Banco | PostgreSQL 16 (H2 em memória no profile `dev` e nos testes) |
| ORM | Hibernate 6 |
| Documentação | springdoc-openapi (Swagger UI) |
| Testes | JUnit 5, Mockito, Spring MockMvc, AssertJ |
| Build | Maven (com Maven Wrapper) |
| Infra | Docker (multi-stage) e Docker Compose |
| CI | GitHub Actions |

---

## Arquitetura em camadas

```text
HTTP ──► controller ──► service ──► repository ──► PostgreSQL
              │             ▲
              │             │
         exception     scheduler (@Scheduled)
     (erros globais)   dispara o ciclo da fila
```

| Camada | Pacote | Responsabilidade |
|--------|--------|------------------|
| HTTP | `controller` | Rotas REST, códigos HTTP, `@Valid` |
| Regras de negócio | `service.TaskService` | CRUD, regras de retry/exclusão, reserva atômica do lote, recuperação de tarefas presas |
| Orquestração | `service.TaskProcessorService` | Um ciclo da fila: recupera presas → reserva lote → processa em paralelo no pool de threads |
| Simulação | `service.TaskProcessingWorker` | Espera simulada e resultado (sucesso/falha) de uma tarefa |
| Agendamento | `scheduler.TaskQueuePollScheduler` | Só dispara o ciclo (`@Scheduled` com *fixed delay*) |
| Persistência | `repository`, `entity` | Spring Data JPA; consultas de reserva e finalização |
| Contratos | `dto`, `mapper`, `validation` | DTOs de entrada/saída, conversão e validação customizada do payload |
| Transversal | `config`, `exception` | OpenAPI, pool de threads, propriedades da fila, handler global de erros |

### Concorrência no processamento

O ponto delicado de uma fila em banco é garantir que **duas threads (ou duas instâncias) não peguem a mesma tarefa**. Aqui isso é feito assim:

1. O worker lê os IDs candidatos (`PENDING`/`RETRYING`, mais antigos primeiro).
2. Para cada ID, executa um **UPDATE condicional e atômico**:
   `UPDATE tasks SET status = 'PROCESSING', attempts = attempts + 1 ... WHERE id = ? AND status IN ('PENDING','RETRYING')`.
   O banco serializa UPDATEs concorrentes na mesma linha. Só um worker recebe "1 linha afetada"; os outros recebem 0 e ignoram a tarefa.
3. A espera simulada roda **fora de transação**, sem segurar conexão nem lock.
4. A finalização também é condicional (`WHERE status = 'PROCESSING'`), então o worker não sobrescreve uma tarefa que mudou de estado no meio do caminho.
5. A entidade tem `@Version` (lock otimista). Se o cliente tentar excluir ou reprocessar uma tarefa que o worker acabou de reservar, a operação falha com **409** em vez de corromper o estado.
6. Tarefas que ficam em `PROCESSING` além de `processing-timeout-ms` (a app caiu, por exemplo) são marcadas como `FAILED` no início do ciclo seguinte e podem ser reprocessadas.

Há um teste de integração que dispara 6 threads disputando 40 tarefas e verifica que nenhuma é reservada duas vezes.

---

## Ciclo de vida da tarefa

```mermaid
stateDiagram-v2
    [*] --> PENDING: POST /api/tasks
    PENDING --> PROCESSING: worker reserva (attempts + 1)
    RETRYING --> PROCESSING: worker reserva (attempts + 1)
    PROCESSING --> COMPLETED: simulação OK
    PROCESSING --> FAILED: simulação falhou ou tempo limite excedido
    FAILED --> RETRYING: POST /api/tasks/{id}/retry (se attempts < maxAttempts)
    COMPLETED --> [*]
```

| Status | Significado |
|--------|-------------|
| `PENDING` | Criada, aguardando o worker |
| `PROCESSING` | Reservada por um worker; simulação em andamento |
| `COMPLETED` | Concluída com sucesso (`processedAt` preenchido) |
| `FAILED` | Falhou (`errorMessage` explica o motivo) |
| `RETRYING` | Reprocessamento pedido; volta para a fila no próximo ciclo |

Regras:

- Cada reserva incrementa `attempts`. Com `maxAttempts = 3`, uma tarefa roda no máximo 3 vezes.
- O retry é **manual** e só vale para `FAILED` com `attempts < maxAttempts`; caso contrário, a API retorna **409**.
- Não é possível excluir uma tarefa em `PROCESSING` (**409**).

Tipos aceitos (`type`): `SEND_EMAIL`, `GENERATE_REPORT`, `PROCESS_FILE`, `SYNC_DATA`, todos simulados.

---

## Como rodar

Pré-requisito: **JDK 21+** (para rodar localmente) ou **Docker** (para rodar tudo em containers).

```bash
git clone https://github.com/augustoemiliano/filas-de-tarefas-simples-Java-Spring-.git
cd filas-de-tarefas-simples-Java-Spring-
```

### Opção 1: Docker Compose (PostgreSQL + aplicação)

```bash
docker compose up --build
```

A imagem da aplicação é construída pelo `Dockerfile` (multi-stage: Maven + JRE 21) e só sobe depois que o PostgreSQL passa no healthcheck. Para usar outras credenciais ou portas, copie `.env.example` para `.env` e edite (o Compose lê o `.env` automaticamente).

Para parar: `docker compose down` (acrescente `-v` para apagar também os dados do banco).

### Opção 2: local, sem Docker (profile `dev` com H2 em memória)

O jeito mais rápido de experimentar: não precisa de banco instalado. Os dados somem ao parar a aplicação.

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

No Windows: `mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev`

### Opção 3: local com PostgreSQL

Suba só o banco com o Compose e rode a API pelo Maven:

```bash
docker compose up -d postgres
./mvnw spring-boot:run
```

A aplicação usa `localhost:5432`, banco `taskqueue`, usuário/senha `postgres` por padrão. Para mudar, exporte as variáveis de [Configuração](#configuração) (o Spring não lê o arquivo `.env` sozinho; no bash: `set -a && source .env && set +a`).

### Endereços

| O quê | URL |
|-------|-----|
| Painel de testes | http://localhost:8080/ |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI (JSON) | http://localhost:8080/v3/api-docs |

Crie uma tarefa e aguarde alguns segundos: o worker roda a cada 10 s (5 s no profile `dev`) e cada tarefa leva de 2 a 5 s.

---

## Endpoints

Base: `/api/tasks`

| Método | Caminho | Descrição | Sucesso | Erros |
|--------|---------|-----------|---------|-------|
| `POST` | `/api/tasks` | Cria tarefa (`PENDING`) | 201 | 400 |
| `GET` | `/api/tasks` | Lista todas (mais recentes primeiro) | 200 | |
| `GET` | `/api/tasks/{id}` | Busca por ID | 200 | 400, 404 |
| `GET` | `/api/tasks/status/{status}` | Filtra por status | 200 | 400 |
| `GET` | `/api/tasks/type/{type}` | Filtra por tipo | 200 | 400 |
| `POST` | `/api/tasks/{id}/retry` | Pede reprocessamento (`FAILED` → `RETRYING`) | 200 | 404, 409 |
| `DELETE` | `/api/tasks/{id}` | Exclui (não permitido em `PROCESSING`) | 204 | 404, 409 |

### Criar tarefa

O `payload` precisa ser um **objeto JSON** (até 10.000 caracteres).

```bash
curl -s -X POST http://localhost:8080/api/tasks \
  -H "Content-Type: application/json" \
  -d '{
    "type": "SEND_EMAIL",
    "payload": { "to": "cliente@email.com", "subject": "Bem-vindo" }
  }'
```

```json
{
  "success": true,
  "data": {
    "id": "6f1c2a9e-8f0b-4a51-9a3e-2b7d4c1e9f10",
    "type": "SEND_EMAIL",
    "payload": { "to": "cliente@email.com", "subject": "Bem-vindo" },
    "status": "PENDING",
    "attempts": 0,
    "maxAttempts": 3,
    "errorMessage": null,
    "createdAt": "2026-11-02T13:59:55.549Z",
    "updatedAt": "2026-11-02T13:59:55.549Z",
    "processedAt": null
  }
}
```

### Consultar

```bash
curl -s http://localhost:8080/api/tasks/6f1c2a9e-8f0b-4a51-9a3e-2b7d4c1e9f10
curl -s http://localhost:8080/api/tasks/status/FAILED
curl -s http://localhost:8080/api/tasks/type/SEND_EMAIL
```

### Reprocessar e excluir

```bash
curl -s -X POST http://localhost:8080/api/tasks/6f1c2a9e-8f0b-4a51-9a3e-2b7d4c1e9f10/retry
curl -s -X DELETE -i http://localhost:8080/api/tasks/6f1c2a9e-8f0b-4a51-9a3e-2b7d4c1e9f10
```

---

## Formato de resposta e erros

Toda resposta (exceto o 204 do DELETE) segue o mesmo envelope: `success` + `data` ou `error`. Os erros são tratados em `GlobalExceptionHandler` e nunca expõem stack trace.

```json
{
  "success": false,
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Existem campos inválidos na requisição.",
    "details": [
      { "field": "type", "message": "O tipo da tarefa é obrigatório." },
      { "field": "payload", "message": "O payload deve ser um objeto JSON." }
    ]
  }
}
```

| HTTP | `code` | Quando |
|------|--------|--------|
| 400 | `VALIDATION_ERROR` | Campo obrigatório ausente, payload que não é objeto ou que é grande demais |
| 400 | `BAD_REQUEST` | JSON malformado, `type`/`status` inválido (a mensagem lista os valores aceitos), ID que não é UUID |
| 404 | `NOT_FOUND` | Tarefa ou rota inexistente |
| 405 | `METHOD_NOT_ALLOWED` | Método HTTP não suportado |
| 409 | `CONFLICT` | Regra de negócio (retry/exclusão não permitidos) ou alteração concorrente |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | `Content-Type` diferente de `application/json` |
| 500 | `INTERNAL_ERROR` | Erro inesperado (detalhes só no log) |

---

## Configuração

Variáveis de ambiente:

| Variável | Padrão | Função |
|----------|--------|--------|
| `SERVER_PORT` | `8080` | Porta HTTP |
| `DB_HOST` | `localhost` | Host do PostgreSQL |
| `DB_PORT` | `5432` | Porta do PostgreSQL |
| `DB_NAME` | `taskqueue` | Nome do banco |
| `DB_USER` | `postgres` | Usuário |
| `DB_PASSWORD` | `postgres` | Senha |
| `SQL_SHOW` / `SQL_FORMAT` | `false` | Loga o SQL do Hibernate |
| `TASK_SCHEDULER_ENABLED` | `true` | Liga/desliga o worker agendado |

Comportamento da fila (`application.yml`, prefixo `task.queue`, validado na inicialização):

| Propriedade | Padrão | Significado |
|-------------|--------|-------------|
| `scheduler-interval-ms` | `10000` | Intervalo entre ciclos (*fixed delay*: conta a partir do fim do ciclo anterior) |
| `max-batch-size` | `5` | Máximo de tarefas reservadas por ciclo |
| `worker-threads` | `2` | Threads que processam o lote em paralelo |
| `max-attempts` | `3` | Tentativas por tarefa (valor gravado na criação) |
| `processing-delay-min-ms` / `processing-delay-max-ms` | `2000` / `5000` | Duração simulada de cada tarefa |
| `processing-timeout-ms` | `60000` | Depois disso, uma tarefa em `PROCESSING` é considerada presa e vira `FAILED` (deve ser maior que o delay máximo) |
| `success-probability` | `0.65` | Probabilidade de sucesso da simulação (0 a 1) |

Profiles:

- **padrão**: PostgreSQL via variáveis acima.
- **`dev`**: H2 em memória (modo PostgreSQL), ciclo a cada 5 s. Não precisa de Docker.
- **`test`** (usado pelos testes): H2, worker agendado desligado, sem delay e sucesso garantido, para testes determinísticos.

---

## Testes e CI

```bash
./mvnw verify
```

São 43 testes, todos rodando com H2 (sem Docker):

| Tipo | Classe | O que cobre |
|------|--------|-------------|
| Unitário | `TaskServiceTest` | Criação, regras de retry/exclusão, reserva parcial do lote |
| Unitário | `TaskProcessingWorkerTest` | Sucesso, falha, tarefa que mudou de estado ou foi excluída |
| Unitário | `TaskProcessorServiceTest` | Ordem do ciclo, falha isolada por tarefa |
| Controller | `TaskControllerTest` (`@WebMvcTest`) | Validação, códigos HTTP, envelope de erro (400/404/405/409/415/500) |
| Integração | `TaskQueueIntegrationTest` | Fluxo completo via HTTP, tamanho do lote, **reserva concorrente sem duplicidade**, recuperação de tarefas presas, lock otimista, OpenAPI |
| Integração | `TaskRetryLifecycleIntegrationTest` | FAILED → retry → ... até esgotar as tentativas |

O workflow [`.github/workflows/ci.yml`](.github/workflows/ci.yml) roda `./mvnw -B verify` e valida o build da imagem Docker a cada push/PR.

---

## Estrutura de pastas

```text
.
├── .github/workflows/ci.yml
├── src/main/java/com/portfolio/taskqueue/
│   ├── config/        # OpenAPI, pool de threads, propriedades da fila
│   ├── controller/    # TaskController
│   ├── dto/           # ApiResponse, CreateTaskRequest, TaskResponse
│   ├── entity/        # TaskEntity (JPA)
│   ├── enums/         # TaskStatus, TaskType
│   ├── exception/     # GlobalExceptionHandler e exceções de domínio
│   ├── mapper/        # TaskMapper (entidade → DTO)
│   ├── repository/    # TaskRepository (consultas de reserva/finalização)
│   ├── scheduler/     # TaskQueuePollScheduler
│   ├── service/       # TaskService, TaskProcessorService, TaskProcessingWorker
│   └── validation/    # @JsonObjectPayload
├── src/main/resources/
│   ├── application.yml
│   ├── application-dev.yml
│   └── static/index.html   # painel de testes
├── src/test/...            # testes unitários e de integração
├── Dockerfile
├── docker-compose.yml
├── .env.example
└── pom.xml
```

---

## Limitações e próximos passos

- O schema é gerado pelo Hibernate (`ddl-auto: update`). Em produção, o ideal seria usar migrações versionadas (Flyway/Liquibase).
- As listagens não são paginadas.
- O retry é manual. Um retry automático com *backoff* seria uma evolução natural.
- Os testes de integração usam H2. Testcontainers com PostgreSQL real aumentaria a fidelidade, especialmente nos testes de concorrência.
- A API não tem autenticação, já que se trata de um projeto de demonstração.
