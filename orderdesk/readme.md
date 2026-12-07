# Spring AI Session Memory (`OrderDesk`)

- **Official Spring AI 2.1.0 Docs:** [Session Memory Overview](https://docs.spring.io/spring-ai/reference/api/session.html) · [Concepts](https://docs.spring.io/spring-ai/reference/api/session/concepts.html) · [ChatClient Integration](https://docs.spring.io/spring-ai/reference/api/session/chat-client.html) · [Event Filtering](https://docs.spring.io/spring-ai/reference/api/session/event-filter.html) · [Compaction](https://docs.spring.io/spring-ai/reference/api/session/compaction.html) · [Recall](https://docs.spring.io/spring-ai/reference/api/session/recall.html) · [JDBC Repository](https://docs.spring.io/spring-ai/reference/api/session/jdbc.html)
- **Prerequisites & Earlier Sessions:**
  - Base setup (Maven, Ollama `qwen2.5:3b`, `application.yaml`, Swagger UI): [`getting-started-withs-spring-ai-ollama-app/readme.md`](../getting-started-withs-spring-ai-ollama-app/readme.md)
  - Legacy `ChatMemory` API (deprecated in `2.1.0`, removed in `3.0.0`): [`spring-ai-chat-memory-guide/readme.md`](../spring-ai-chat-memory-guide/readme.md)

---

## 1. Why Session Memory Replaces `ChatMemory` in Spring AI `2.1.0`

Legacy `ChatMemory` stored a flat, mutable list of messages per conversation ID and had key limitations: `JdbcChatMemoryRepository` dropped tool calls/results, and naive message-count windows could cut right between a tool call and its response.

**Session Memory** fixes this with two core ideas:
1. **Append-only event log (`SessionEvent`):** Every message (user, assistant, tool call, tool response, media, reasoning) and lifecycle marker (`COMPACTION`) is appended once and never mutated or deleted during normal operation.
2. **Turn-aware active view (`CompactionBoundary` + `EventFilter`):** Prompts are assembled from a projection of the log on **turn boundaries** (1 user message + all assistant/tool rounds until the next user message), so the model never sees an orphaned tool result or an answer without its question.

---

## 2. Core Class Architecture

![Spring AI Session Core Classes](https://docs.spring.io/spring-ai/reference/_images/session/session-core-classes.svg)

*Source: [Spring AI Reference — Session Core Classes](https://docs.spring.io/spring-ai/reference/_images/session/session-core-classes.svg)*

```mermaid
classDiagram
    class SessionService {
        <<interface>>
        +create(request) Session
        +findById(id) Session
        +findByMetadata(name, value) List~Session~
        +appendEvent(event)
        +appendMessage(id, message)
        +getEvents(id, filter) List~SessionEvent~
        +getMessages(id) List~Message~
        +getActiveMessages(id) List~Message~
        +compact(id, trigger, strategy) CompactionResult
        +delete(id)
        +deleteExpiredSessions(before) int
    }

    class DefaultSessionService {
        +builder()
    }

    class SessionRepository {
        <<interface>>
        +save(session) Session
        +saveIfAbsent(session) boolean
        +findById(id) Session
        +findByMetadata(name, value) List~Session~
        +delete(id)
        +deleteExpiredSessions(before) int
        +appendEvent(event)
        +appendEvents(id, events, expectedVersion) boolean
        +getEventVersion(id) long
        +findEvents(id, filter) List~SessionEvent~
    }

    class InMemorySessionRepository
    class JdbcSessionRepository

    class Session {
        +id
        +createdAt
        +expiresAt
        +metadata: Map
    }

    class SessionEvent {
        +id
        +sessionId
        +timestamp
        +type: EventType
        +message: Message
        +payload: Map
        +metadata: Map
        +hasMessage() boolean
        +isSynthetic() boolean
        +isTurnStart() boolean
    }

    class EventType {
        +name
        +MESSAGE$
        +COMPACTION$
        +of(name)$ EventType
        +canCarryMessage() boolean
    }

    class EventFilter {
        <<record>>
        +activeView
        +messageTypes
        +eventTypes
        +excludeSynthetic
        +window: Window
        +all()$
        +active()$
        +lastN(n)$
        +merge(other) EventFilter
        +apply(events) List~SessionEvent~
    }

    class CompactionBoundary {
        <<record>>
        +pinnedEventIds
        +summaryEventIds
        +preservedEventIds
        +project(log)$ List~SessionEvent~
    }

    SessionService <|.. DefaultSessionService
    DefaultSessionService --> SessionRepository : persists through
    SessionRepository <|.. InMemorySessionRepository
    SessionRepository <|.. JdbcSessionRepository
    SessionService ..> Session : creates, finds
    SessionService ..> SessionEvent : appends, reads
    SessionService ..> EventFilter : reads with
    SessionEvent "*" --> "1" Session : belongs to (sessionId)
    SessionEvent --> EventType
    EventFilter ..> CompactionBoundary : projects the view with
```

### How Each Core Type Works

| Type | Responsibility | Key Details |
| --- | --- | --- |
| **`SessionService`** & **`DefaultSessionService`** | Primary application & advisor API | Manages session lifecycle, event appends, active-view reads (`getActiveMessages`), keyword search (`searchEvents`), compaction (`compact`), and expiration cleanup (`deleteExpiredSessions`). |
| **`SessionRepository`** | Persistence SPI | Implemented by `InMemorySessionRepository` (for tests/local in-memory) and `JdbcSessionRepository` (for SQL DBs). Uses optimistic locking (`expectedVersion`) so concurrent compactions cannot collide. |
| **`Session`** | Immutable conversation identity & metadata | Holds `id`, `createdAt`, `expiresAt` (60-day default TTL when created by `SessionService`), and `metadata` map (`SessionAttributes.PRINCIPAL_NAME`, `AGENT_NAME`, `AGENT_VERSION`, `AGENT_MODEL`). Does **not** embed messages directly. |
| **`SessionEvent`** | Immutable log entry | Wraps either a Spring AI `Message` (when `type == EventType.MESSAGE`) or a structured JSON `payload` map for custom/lifecycle events. Exposes `hasMessage()`, `isSynthetic()` (for compaction summary turns), and `isTurnStart()` (marks real `UserMessage` turn boundaries). |
| **`EventType`** | Open event taxonomy | Built-in `EventType.MESSAGE` and `EventType.COMPACTION`, or custom types via `EventType.of("MY_APP.PROGRESS")` (uppercase/digits/underscores/dots, max 64 chars). Only `MESSAGE` events participate in prompts and compaction. |
| **`EventFilter`** | Read-side query & windowing | Selects whole log (`EventFilter.all()`) vs. active view (`EventFilter.active()`), filters by `messageTypes` / `eventTypes` / `excludeSynthetic`, and slices `lastN(n)`. **`lastN` always extends backward to the start of the turn it lands in**, keeping turns intact. |
| **`CompactionBoundary`** | Append-only view projection | Stored as the payload of a `COMPACTION` event. Lists `pinnedEventIds` (latest stored system prompt / preamble), `summaryEventIds` (synthetic summary turn), and `preservedEventIds` (recent verbatim turns). Everything older stays in the log for recall, hidden from the active prompt. |

---

## 3. Filtering, Compaction & Recall Explained

### 3.1 Read-Side (`EventFilter`) vs. Write-Side (`MessageFilter`)

- **`EventFilter` (Read side):** Controls which stored `SessionEvent` items are loaded into the prompt. Excluded events remain in the database log.
  - `EventFilter.all()` — whole raw log (boundaries + covered turns included).
  - `EventFilter.active()` — message events in the active view defined by the latest `COMPACTION` boundary.
  - `EventFilter.lastN(n)` — newest `n` matching events, extended back to the turn start (`SessionEvent.isTurnStart()`).
  - Per-request override on `ChatClient`: pass `SessionMemoryAdvisor.EVENT_FILTER_CONTEXT_KEY`.
- **`MessageFilter` (Write side):** Configured on `SessionMemoryAdvisor` to control which messages get persisted in the first place (e.g., `MessageFilter.skipEmptyMessages()` is default; `MessageFilter.containsText("secret").negate()`). Tool calls and tool results are **always** stored regardless of `MessageFilter`.

### 3.2 Compaction (`CompactionTrigger` + `CompactionStrategy`)

When conversations grow long, compaction appends a `COMPACTION` boundary (never mutating/deleting old rows):
- **Triggers (when to compact):**
  - `new TurnCountTrigger(20)` — triggers after 20 non-synthetic user turns.
  - `TokenCountTrigger.builder().threshold(4000).build()` — triggers when estimated prompt tokens cross 4,000.
  - `CompositeCompactionTrigger.anyOf(...)` — combines multiple triggers.
- **Strategies (what stays in the view):**
  - `WindowCompactionStrategy.builder().lastEvents(20).build()`
  - `WindowCompactionStrategy.builder().lastTurns(10).build()`
  - `WindowCompactionStrategy.builder().tokenBudget(4000).build()`
  - Optional `ChatModelSummarizer` (passed to `WindowCompactionStrategy`) summarizes covered turns into a synthetic summary turn (`SessionEvent.isSynthetic() == true`).

### 3.3 Recall (`SessionService.searchEvents` & `SessionRecallTools`)

Because covered messages stay in the log, you can search across the **entire history** (not just the active view):
- **Programmatic search:** `sessionService.searchEvents(sessionId, EventQuery.keyword("invoice"))` (supports `keywords(...)`, `MatchMode.ANY` / `ALL`, `since(...)`, `page`, `pageSize`).
- **Model-callable tool (`conversation_search`):** Attach `SessionRecallTools.builder(sessionService).build()` to `ChatClient` so the LLM can look up older facts evicted by compaction (optionally passing `sessionId` automatically via `SessionAdvisors.builder(sessionService).sessionIdInToolContext(true)`).

---

## 4. `OrderDesk` Setup (Spring Boot + H2 + JDBC Session Starter)

### 4.1 Dependencies (`pom.xml`)

In [`pom.xml`](pom.xml#L48-L56), legacy `spring-ai-starter-model-chat-memory-repository-jdbc` and `hsqldb` are replaced with:

```xml
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-starter-model-session-jdbc</artifactId>
</dependency>
<dependency>
    <groupId>com.h2database</groupId>
    <artifactId>h2</artifactId>
    <scope>runtime</scope>
</dependency>
```

- `spring-ai-starter-model-session-jdbc` pulls in `spring-ai-session`, `spring-ai-session-advisor`, `spring-ai-session-jdbc`, and auto-configurations that create `JdbcSessionRepository` and `SessionService` beans from your `DataSource`.
- **Why H2 instead of HSQLDB?** In Spring AI `2.1.0`, `JdbcSessionRepository` supports **PostgreSQL, MySQL, MariaDB, Microsoft SQL Server, and H2** out of the box (creating `AI_SESSION`, `AI_SESSION_INDEX`, and `AI_SESSION_EVENT`). HSQLDB has no built-in Session dialect yet and rejects startup with `IllegalStateException`.

### 4.2 Configuration (`application.yaml`)

In [`application.yaml`](src/main/resources/application.yaml#L11-L19):

```yaml
spring:
  ai:
    chat:
      retry:
        max-attempts: 1
    session:
      repository:
        jdbc:
          initialize-schema: always
  datasource:
    url: jdbc:h2:file:./data/orderdesk-session
```

### 4.3 Controller ([`SessionMemoryController`](src/main/java/com/maahi/com/orderdesk/controller/SessionMemoryController.java))

[`SessionMemoryController`](src/main/java/com/maahi/com/orderdesk/controller/SessionMemoryController.java#L16-L82) injects `supportClient` (`@Qualifier("supportClient")`) and auto-configured `SessionService`, wires `SessionMemoryAdvisor.builder(sessionService).build()`, and exposes `/api/v1/session` endpoints:

- `GET /api/v1/session/chat/{customer_id}?q=...` — stateless baseline without memory advisor.
- `POST /api/v1/session/chat/{customer_id}` — stateful chat passing `.param(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY, customer_id)`.
- `GET /api/v1/session/chat/history/{customer_id}` — reads active messages via `sessionService.getActiveMessages(customer_id)`.
- `DELETE /api/v1/session/chat/{customer_id}` — deletes the session and all its events via `sessionService.delete(customer_id)`.
- `GET /api/v1/session/ask-with-usage?question=...` — returns answer + token usage metadata.

---

## 5. Testing with `curl`

```bash
# 1. Stateful session chat (creates session "priya" automatically on first call)
curl -X POST "http://localhost:8080/api/v1/session/chat/priya" \
  -H "Content-Type: text/plain" \
  -d "Hi, I am Priya. My order number is ORD-1042."

curl -X POST "http://localhost:8080/api/v1/session/chat/priya" \
  -H "Content-Type: text/plain" \
  -d "What is my order number?"

# 2. Inspect active messages for Priya
curl "http://localhost:8080/api/v1/session/chat/history/priya"

# 3. Verify isolation with Rahul
curl -X POST "http://localhost:8080/api/v1/session/chat/rahul" \
  -H "Content-Type: text/plain" \
  -d "What is my order number?"

# 4. Delete Priya's session
curl -X DELETE "http://localhost:8080/api/v1/session/chat/priya"
```

---

## 6. Session Notes & Q&A

### Q: `SessionAdvisors` vs `SessionMemoryAdvisor` — what is the difference?

`SessionAdvisors` is a builder/factory that packages **two advisors** (`SessionTurnAdvisor` + `SessionMemoryAdvisor`) as a `List<Advisor>` at their default orders around `ChatClient`'s tool-calling loop, plus the `SessionAdvisors.session(sessionId)` helper.

| Option | Scope | What It Gives You |
| --- | --- | --- |
| **`SessionMemoryAdvisor` alone** | Inside the tool-calling loop (`HIGHEST_PRECEDENCE + 1000`, runs on **every model round**) | Loads active view (`EventFilter`) into the prompt and persists user messages, tool results (when followed by a model round), and assistant replies. **No compaction**, and **`returnDirect` tool results are not stored**. |
| **`SessionAdvisors.builder(sessionService)`** (`SessionTurnAdvisor` + `SessionMemoryAdvisor`) | **Turn advisor outside** the loop (`HIGHEST_PRECEDENCE + 200`) + **Memory advisor inside** (`HIGHEST_PRECEDENCE + 1000`) | Full session lifecycle: history + **compaction** (`TurnCountTrigger` + `WindowCompactionStrategy` / summarization, optional `asyncCompaction(true)`), **stores `returnDirect` tool results**, reconciles earlier unanswered tool calls, and optional `sessionIdInToolContext(true)` for recall tools. |
| **`SessionTurnAdvisor` alone** | Outside the tool-calling loop (`HIGHEST_PRECEDENCE + 200`, runs **once per `ChatClient` call**) | Manages session creation, compaction, and dangling tool results—stores **zero** user/assistant conversation messages on its own. |

```java
// SessionMemoryAdvisor alone (history only, no compaction)
SessionMemoryAdvisor memoryAdvisor = SessionMemoryAdvisor.builder(sessionService)
        .eventFilter(EventFilter.lastN(50))
        .build();

// SessionAdvisors (full setup: SessionTurnAdvisor + SessionMemoryAdvisor)
List<Advisor> sessionAdvisors = SessionAdvisors.builder(sessionService)
        .compaction(new TurnCountTrigger(20),
                WindowCompactionStrategy.builder().lastTurns(10).build())
        .asyncCompaction(true)
        .memory(m -> m.eventFilter(EventFilter.lastN(50)))
        .build();

// Per-request usage:
// .advisors(a -> a.advisors(sessionAdvisors))
// .advisors(SessionAdvisors.session(customerId))
```
