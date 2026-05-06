# Fila de tarefas simples (Java & Spring Boot)

API REST que **enfileira tarefas**, persiste em **PostgreSQL** e as **processa em background** (worker com agendamento), simulando sucesso ou falha. Projeto pensado para **portfólio**: camadas bem separadas, validação, tratamento global de erros, OpenAPI, Docker Compose e painel web para testes.

**Repositório sugerido no GitHub:** `filas-de-tarefas-simples` · **Pasta do projeto / artefato Maven:** `simple-task-queue-api`.

---

## Índice

1. [O que este projeto faz](#1-o-que-este-projeto-faz)
2. [Stack tecnológica](#2-stack-tecnológica)
3. [Pré-requisitos (o que instalar)](#3-pré-requisitos-o-que-instalar)
4. [Instalação e execução — passo a passo](#4-instalação-e-execução--passo-a-passo)
5. [Como saber se está funcionando](#5-como-saber-se-está-funcionando)
6. [Configuração (variáveis e fila)](#6-configuração-variáveis-e-fila)
7. [API REST — resumo](#7-api-rest--resumo)
8. [Painel web, Swagger e exemplos cURL](#8-painel-web-swagger-e-exemplos-curl)
9. [Arquitetura e fluxo da fila](#9-arquitetura-e-fluxo-da-fila)
10. [Status e tipos de tarefa](#10-status-e-tipos-de-tarefa)
11. [Estrutura de pastas](#11-estrutura-de-pastas)
12. [Segurança e boas práticas](#12-segurança-e-boas-práticas)
13. [Solução de problemas](#13-solução-de-problemas)
14. [Melhorias futuras e licença](#14-melhorias-futuras-e-licença)

---

## 1. O que este projeto faz

| Para quem vê | Comportamento |
|--------------|----------------|
| **Cliente da API** | Envia tarefas (`POST`), consulta, filtra por status/tipo, pede **retry** em falhas ou **exclui** tarefas (com regras). |
| **Sistema** | Salva tarefas como **PENDING**, um **worker** periódico reserva lotes, marca **PROCESSING**, simula delay (2–5 s) e finaliza em **COMPLETED** ou **FAILED**. |
| **Você (desenvolvedor)** | Código em camadas (controller → service → repository), DTOs na API, entidades só na persistência, documentação Swagger e `.env` para segredos. |

Não há envio real de e-mail nem processamento de arquivos: tudo é **simulado** com logs controlados, adequado para demonstrar o padrão de fila sem integrações externas pesadas.

---

## 2. Stack tecnológica

| Camada | Tecnologia |
|--------|------------|
| Linguagem | **Java 21** (bytecode; roda em JDK 21 ou superior, ex.: 25) |
| Framework | **Spring Boot 3.3** |
| API | Spring Web (REST) |
| Persistência | Spring Data **JPA**, **Hibernate** |
| Banco | **PostgreSQL** 16 (via Docker Compose) |
| Validação | Jakarta Bean Validation |
| Código | Sem Lombok (menos surpresas em JDK muito novo) |
| Documentação | **Springdoc OpenAPI** (Swagger UI) |
| Build | **Maven** + **Maven Wrapper** (`./mvnw`) |
| Ambiente local | **Docker Compose** (PostgreSQL) |
| Front de teste | `static/index.html` servido pela própria aplicação |

---

## 3. Pré-requisitos (o que instalar)

Antes de começar, você precisa de:

1. **Git** — para clonar o repositório (se ainda não tiver o código).
2. **Docker** e **Docker Compose** — para subir o PostgreSQL sem instalar o banco na máquina.
3. **JDK 21 ou superior** com **`javac`** (compilador), não só o runtime `java`.
   - Em **Fedora/RHEL**: o pacote `java-*-openjdk` costuma ser só runtime; instale **`*-openjdk-devel`** (ex.: `java-21-openjdk-devel` ou `java-25-openjdk-devel`).
   - Confira: `java -version` **e** `javac -version` devem funcionar.
4. **(Opcional)** Maven instalado (`mvn`). Se não quiser instalar, use **`./mvnw`** que já vem no projeto.

**Porta 5432** no computador deve estar livre para o container do Postgres (ou ajuste o mapeamento no `docker-compose.yml` e o `.env`).

---

## 4. Instalação e execução — passo a passo

Siga na ordem. Os caminhos assumem que você está na pasta **`simple-task-queue-api`** (raiz do `pom.xml`).

### Passo 1 — Clonar ou copiar o projeto

```bash
git clone <url-do-seu-repositorio> filas-de-tarefas-simples
cd filas-de-tarefas-simples/simple-task-queue-api
```

*(Se o repositório já for só esta pasta, `cd` direto nela.)*

### Passo 2 — Configurar variáveis de ambiente

```bash
cp .env.example .env
```

Edite `.env` se quiser outra senha ou porta. O conteúdo típico é:

```env
SERVER_PORT=8080
DB_HOST=localhost
DB_PORT=5432
DB_NAME=taskqueue
DB_USER=postgres
DB_PASSWORD=postgres
```

> **Importante:** o Spring Boot **não lê o arquivo `.env` sozinho**. No terminal **bash**, na mesma sessão em que vai subir a API:

```bash
set -a && source .env && set +a
```

Em outras ferramentas, exporte as mesmas variáveis na IDE, em um script de inicialização ou use um mecanismo do seu ambiente (ex.: systemd, Docker só para o app, etc.).

### Passo 3 — Subir o PostgreSQL com Docker

```bash
docker compose up -d
```

Aguarde o container ficar saudável. Isso cria o banco `taskqueue` com o usuário/senha do `.env` (ou padrões do compose).

**Conflito de porta 5432:** se algo já usa 5432, altere no `docker-compose.yml` o mapeamento (ex.: `"5433:5432"`) e no `.env` use `DB_PORT=5433`.

**Fedora + SELinux:** se volumes com Docker falharem, consulte a documentação de volumes com label `:Z` para o diretório do projeto.

### Passo 4 — Garantir JDK e `JAVA_HOME` (se `./mvnw` reclamar)

Exemplo **Fedora** com Java 25:

```bash
sudo dnf install java-25-openjdk-devel
unset JAVA_HOME
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk
export PATH="$JAVA_HOME/bin:$PATH"
javac -version
```

Ou com **Java 21 LTS**:

```bash
sudo dnf install java-21-openjdk-devel
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
export PATH="$JAVA_HOME/bin:$PATH"
```

Se `JAVA_HOME` apontar só para JRE (sem `javac`), o `mvnw` falha. **Não** deixe `JAVA_HOME` vazio no `.env`; ou exporte no shell ou use um caminho completo do JDK.

### Passo 5 — Executar a aplicação

Com o `.env` já exportado no mesmo terminal:

```bash
chmod +x ./mvnw   # se necessário no Linux
./mvnw spring-boot:run
```

Alternativa sem permissão de execução:

```bash
bash ./mvnw spring-boot:run
```

Com Maven global:

```bash
mvn spring-boot:run
```

**Perfil opcional** (SQL formatado no log, para depuração):

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments=--spring.profiles.active=dev
```

A API sobe em **`http://localhost:8080`** (ou na porta `SERVER_PORT`).

---

## 5. Como saber se está funcionando

1. **Logs** — deve aparecer algo como `Started TaskQueueApplication` e conexão com Hikari/Postgres sem erro.
2. **Navegador** — abra [http://localhost:8080/](http://localhost:8080/): o painel de testes deve carregar.
3. **Swagger** — [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html).
4. **Criar uma tarefa** no painel e aguardar **~10–20 segundos**: o status deve sair de **PENDING** (worker ~10 s + simulação 2–5 s). O painel atualiza a lista **automaticamente a cada 5 segundos**.

---

## 6. Configuração (variáveis e fila)

### Variáveis de ambiente principais

| Variável | Função | Exemplo |
|----------|--------|---------|
| `SERVER_PORT` | Porta HTTP da API | `8080` |
| `DB_HOST` | Host do PostgreSQL | `localhost` |
| `DB_PORT` | Porta do PostgreSQL | `5432` |
| `DB_NAME` | Nome do banco | `taskqueue` |
| `DB_USER` | Usuário | `postgres` |
| `DB_PASSWORD` | Senha | `postgres` |
| `SQL_SHOW` | Exibir SQL Hibernate no log (`true`/`false`) | `false` |
| `SQL_FORMAT` | Formatar SQL no log (`true`/`false`) | `false` |

### Comportamento da fila (`application.yml`)

| Propriedade | Significado | Padrão (exemplo) |
|-------------|-------------|-------------------|
| `task.queue.scheduler-interval-ms` | Intervalo entre **ciclos** do worker (*fixed delay*: após terminar o ciclo anterior) | `10000` |
| `task.queue.max-batch-size` | Máximo de tarefas reservadas por ciclo | `5` |
| `task.queue.processing-delay-min-ms` / `max-ms` | Delay simulado por tarefa | `2000` – `5000` |
| `task.queue.success-probability` | Probabilidade de sucesso na simulação (0–1) | `0.65` |

---

## 7. API REST — resumo

**Base:** `/api/tasks`

| Método | Caminho | Descrição |
|--------|---------|-----------|
| `POST` | `/api/tasks` | Cria tarefa (`PENDING`, `attempts=0`, `maxAttempts=3`) |
| `GET` | `/api/tasks` | Lista todas (ordem por criação) |
| `GET` | `/api/tasks/{id}` | Busca por UUID |
| `GET` | `/api/tasks/status/{status}` | Filtra por status |
| `GET` | `/api/tasks/type/{type}` | Filtra por tipo |
| `POST` | `/api/tasks/{id}/retry` | Retry (só `FAILED`, `attempts < maxAttempts`) |
| `DELETE` | `/api/tasks/{id}` | Exclui (não permitido em `PROCESSING`) |

### Corpo padronizado

**Sucesso:**

```json
{
  "success": true,
  "data": { }
}
```

**Erro:**

```json
{
  "success": false,
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Existem campos inválidos na requisição.",
    "details": [
      { "field": "type", "message": "O tipo da tarefa é obrigatório." }
    ]
  }
}
```

**HTTP:** `201` criação, `200` consultas/retry, `204` exclusão, `400` validação, `404` não encontrado, `409` regra de negócio, `500` erro interno (sem stack trace na resposta).

---

## 8. Painel web, Swagger e exemplos cURL

### Painel web

- **URL:** [http://localhost:8080/](http://localhost:8080/)  
- Criar tarefa (tipo + JSON), filtrar lista, **Repetir** / **Excluir**, links para Swagger.  
- A tabela **atualiza sozinha a cada 5 s**; o botão “Atualizar lista agora” força imediatamente.

### Swagger

- UI: [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)  
- OpenAPI JSON: [http://localhost:8080/v3/api-docs](http://localhost:8080/v3/api-docs)

### cURL — criar tarefa

```bash
curl -s -X POST http://localhost:8080/api/tasks \
  -H "Content-Type: application/json" \
  -d '{
    "type": "SEND_EMAIL",
    "payload": {
      "to": "cliente@email.com",
      "subject": "Bem-vindo",
      "message": "Cadastro recebido com sucesso."
    }
  }'
```

### cURL — listar pendentes

```bash
curl -s http://localhost:8080/api/tasks/status/PENDING
```

### cURL — retry

```bash
curl -s -X POST http://localhost:8080/api/tasks/COLE-O-UUID-AQUI/retry
```

---

## 9. Arquitetura e fluxo da fila

### Camadas (responsabilidade única)

| Camada | Pacote | Função |
|--------|--------|--------|
| HTTP | `controller` | Rotas, códigos HTTP, `@Valid` |
| Regras de negócio | `service` (`TaskService`) | CRUD, retry, *claim* do lote com lock pessimista |
| Orquestração | `service` (`TaskProcessorService`) | Encadeia *claim* + processamento |
| Simulação | `service` (`TaskProcessingWorker`) | Delay, sucesso/falha, transação `REQUIRES_NEW` |
| Agendamento | `scheduler` (`TaskQueuePollScheduler`) | Só dispara o ciclo (`@Scheduled`) |
| Dados | `repository`, `entity` | JPA |
| Contratos | `dto`, `mapper` | Sem expor entidade na API |
| Transversal | `config`, `exception` | OpenAPI, propriedades, erros |

> O agendador **não** se chama `TaskScheduler`: esse nome colide com o bean interno do Spring Boot para `@EnableScheduling`. Por isso a classe é **`TaskQueuePollScheduler`**.

### Fluxo (visão de negócio)

1. Cliente chama `POST /api/tasks` → tarefa **PENDING**.  
2. A cada ciclo (~10 s configuráveis), até **5** tarefas **PENDING** ou **RETRYING** são bloqueadas → **PROCESSING**, `attempts++`.  
3. Para cada uma: espera simulada 2–5 s → **COMPLETED** ou **FAILED** + `processedAt` / `errorMessage`.  
4. Se **FAILED** e ainda houver tentativas, `POST .../retry` → **RETRYING** e volta ao fluxo.

```mermaid
flowchart LR
  A[PENDING / RETRYING] --> B[PROCESSING]
  B --> C[COMPLETED]
  B --> D[FAILED]
  D -->|retry| E[RETRYING]
  E --> B
```

---

## 10. Status e tipos de tarefa

### Status

| Status | Significado |
|--------|-------------|
| `PENDING` | Na fila, aguardando o worker |
| `PROCESSING` | Sendo processada (simulação em andamento) |
| `COMPLETED` | Concluída com sucesso |
| `FAILED` | Falhou na última execução |
| `RETRYING` | Usuário pediu reprocessamento; aguarda novo ciclo |

### Tipos (`TaskType`)

`SEND_EMAIL`, `GENERATE_REPORT`, `PROCESS_FILE`, `SYNC_DATA` — todos apenas **simulados**.

---

## 11. Estrutura de pastas

```text
simple-task-queue-api/
├── src/main/java/com/portfolio/taskqueue/
│   ├── config/
│   ├── controller/
│   ├── dto/
│   ├── entity/
│   ├── enums/
│   ├── exception/
│   ├── mapper/
│   ├── repository/
│   ├── scheduler/
│   ├── service/
│   └── TaskQueueApplication.java
├── src/main/resources/
│   ├── application.yml
│   ├── application-dev.yml
│   └── static/
│       └── index.html          # Painel em http://localhost:8080/
├── docker-compose.yml
├── .env.example
├── .gitignore
├── mvnw / mvnw.cmd / .mvn/wrapper/
├── pom.xml
└── README.md
```

---

## 12. Segurança e boas práticas

- Credenciais e URL do banco vêm de **variáveis de ambiente**; `.env.example` é modelo; **`.env` não deve ir ao Git**.  
- **Não** logar payload sensível em claro.  
- Entidades JPA **não** são retornadas na API — só DTOs.  
- Erros tratados globalmente; cliente recebe mensagem amigável, **não** stack trace.  
- Repositório só acesso a dados; regras no **service**.

---

## 13. Solução de problemas

| Sintoma | Causa provável | O que fazer |
|---------|----------------|-------------|
| Porta 5432 em uso | Outro Postgres ou Podman/`pasta` | Liberar a porta ou mudar mapeamento + `DB_PORT`. |
| `mvn` / `mvnw` não encontrado | Maven não instalado ou não no PATH | Usar `bash ./mvnw` ou `sudo dnf install maven`. |
| `release version 21 not supported` | JDK antigo ou só JRE | Instalar **JDK 21+** com `javac`; conferir `mvn -version`. |
| `JAVA_HOME ... not defined correctly` | `JAVA_HOME` sem `javac` ou errado | `unset JAVA_HOME`; exportar caminho do **`-devel`**. |
| `target/` permissão negada | `target/` criado como **root** (ex.: Maven em Docker) | `sudo chown -R "$USER:$USER" target` ou `sudo rm -rf target`. Use `docker run -u "$(id -u):$(id -g)"` ao compilar no volume. |
| `Failed to clean ... createdFiles.lst` | Mesmo problema de dono `root` no `target/` | Igual acima. |
| Tarefa sempre PENDING na tela | UI sem atualizar ou worker não rodou ainda | Aguardar ~15 s; usar painel (atualização auto 5 s) ou Swagger; ver logs da aplicação. |
| Bean `taskScheduler` duplicado | Nome de classe conflitando com Spring | Este repositório já usa `TaskQueuePollScheduler`. |
| Erro Lombok / `TypeTag` ao compilar | Versão antiga do projeto com Lombok | Versão atual **sem Lombok**; use JDK 21+. |

---

## 14. Melhorias futuras e licença

- Autenticação **JWT**  
- Fila real (**RabbitMQ**, **AWS SQS**)  
- **Métricas** (Prometheus), logs estruturados  
- Testes unitários e de integração  
- Paginação nas listagens  
- **WebSocket** para push de status  

**Versão:** `1.0.0-SNAPSHOT` — adequada para portfólio e evolução incremental.

**Licença:** defina no repositório (ex.: MIT), conforme sua preferência.
