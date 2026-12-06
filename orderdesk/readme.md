# Spring AI Chat Memory: Keep Conversation History (`OrderDesk`)

- **Tutorial Reference:** [HowToDoInJava — Spring AI Chat Memory: Keep Conversation History](https://howtodoinjava.com/spring-ai/spring-ai-chat-memory/)
- **Official Spring AI 2.1.0 Docs:** [Chat Memory](https://docs.spring.io/spring-ai/reference/api/chat-memory.html) · [Session Memory (2.1.0+ Replacement)](https://docs.spring.io/spring-ai/reference/api/session.html)
- **Prerequisites & Earlier Sessions:**
  - Base setup (Maven, Ollama `qwen2.5:3b`, `application.yaml`, Swagger UI): [`getting-started-withs-spring-ai-ollama-app/readme.md`](../getting-started-withs-spring-ai-ollama-app/readme.md)
  - `ChatClient` fluent API (`supportClient`, `summaryClient`, `.entity()`, `.chatResponse()`): [`spring-ai-chat-api-fluent-guide/readme.md`](../spring-ai-chat-api-fluent-guide/readme.md)
  - System prompts, `.st` templates, and few-shot evaluation: [`spring-ai-prompts-guide/readme.md`](../spring-ai-prompts-guide/readme.md)
  - Structured output (`BeanOutputConverter`, records, lists, maps, native JSON): [`spring-ai-structured-output-guide/readme.md`](../spring-ai-structured-output-guide/readme.md)
  - Streaming responses with Server-Sent Events: [`spring-ai-streaming-sse-guide/readme.md`](../spring-ai-streaming-sse-guide/readme.md)

---

## 1. Why Follow-Up Questions Need Conversation Context

LLMs are stateless between HTTP calls. If a customer says *"Hi, I am Priya. My order number is ORD-1042"* and then sends a follow-up *"What is my order number?"* to a stateless endpoint (such as [`GET /api/v1/memory/chat/{customer_id}`](src/main/java/com/maahi/com/orderdesk/controller/MemoryChatController.java#L30-L41)), the second prompt contains none of the previous exchange—so the model cannot recall `ORD-1042`.

**Chat Memory** solves this by:
1. Loading prior messages for a given conversation ID before calling the model (`before` advisor hook).
2. Sending `[system rules] + [conversation history] + [new user message]` to the LLM.
3. Saving the new user message and assistant reply after the call completes (`after` advisor hook).

```text
POST /api/v1/memory/chat/priya ("What is my order number?")
   │
   ▼
MessageChatMemoryAdvisor (param: ChatMemory.CONVERSATION_ID = "priya")
   ├─► 1. Reads last N messages for "priya" from ChatMemory (HSQLDB)
   ├─► 2. Prepends history + calls Ollama (qwen2.5:3b) via supportClient
   └─► 3. Appends new USER + ASSISTANT messages back to SPRING_AI_CHAT_MEMORY
```

---

## 2. Core Spring AI Chat Memory Building Blocks

| Component | Role in `OrderDesk` |
| --- | --- |
| `ChatMemory` | High-level contract (`add`, `get`, `clear`) scoped by conversation ID |
| `MessageWindowChatMemory` | Evicts older messages once a conversation exceeds `maxMessages` (default `20`; configured to `10` in `OrderDesk`) |
| `ChatMemoryRepository` | Storage SPI: `InMemoryChatMemoryRepository` (default, lost on restart) vs. `JdbcChatMemoryRepository` (persistent SQL table `SPRING_AI_CHAT_MEMORY`) |
| `MessageChatMemoryAdvisor` | `ChatClient` advisor that automatically loads history before each call and persists each exchange |
| `ChatMemory.CONVERSATION_ID` | Advisor context key (`"chat_memory_conversation_id"`) isolating one customer's history from another's |

> **Spring AI `2.1.0` Deprecation Notice:** `ChatMemory`, `MessageWindowChatMemory`, `JdbcChatMemoryRepository`, and `MessageChatMemoryAdvisor` are marked `@Deprecated(forRemoval = true)` in Spring AI `2.1.0` (slated for removal in `3.0.0`) in favor of **Session Memory** (`SessionService` + `SessionAdvisors`). See [Section 6](#6-session-notes--qa-chatmemory-deprecation-in-spring-ai-210) for the full migration mapping.

---

## 3. Dependencies & JDBC Configuration

### 3.1 Maven Dependencies (`pom.xml`)

In [`pom.xml`](pom.xml#L48-L56), we add the Spring AI JDBC Chat Memory starter alongside HSQLDB (for local file-backed persistence without running an external DB server):

```xml
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-starter-model-chat-memory-repository-jdbc</artifactId>
</dependency>
<dependency>
    <groupId>org.hsqldb</groupId>
    <artifactId>hsqldb</artifactId>
    <scope>runtime</scope>
</dependency>
```

- `spring-ai-starter-model-chat-memory-repository-jdbc` auto-configures `JdbcChatMemoryRepository` and brings `spring-boot-starter-jdbc` + HikariCP.
- `org.hsqldb:hsqldb` provides an embedded file-backed SQL database driver.

### 3.2 Application Properties (`application.yaml`)

In [`application.yaml`](src/main/resources/application.yaml#L11-L29):

```yaml
spring:
  ai:
    chat:
      memory:
        repository:
          jdbc:
            initialize-schema: always
      retry:
        max-attempts: 1
  datasource:
    url: jdbc:hsqldb:file:./data/orderdesk

logging:
  level:
    org:
      springframework:
        ai:
          chat:
            client:
              advisor: DEBUG
```

- `jdbc:hsqldb:file:./data/orderdesk` persists the database under `./data/` so messages survive application restarts.
- `initialize-schema: always` ensures `SPRING_AI_CHAT_MEMORY` is created automatically even for file-based HSQLDB (since Spring Boot's default `embedded` mode only initializes in-memory URLs).
- `logging.level.org.springframework.ai.chat.client.advisor: DEBUG` lets you inspect advisor execution in the console.

---

## 4. Configuration & Controller Implementation

### 4.1 Customizing the Window Size (`ChatMemoryConfig`)

By default, Spring AI auto-configures a `MessageWindowChatMemory` with `maxMessages = 20`. Defining our own `ChatMemory` bean in [`ChatMemoryConfig`](src/main/java/com/maahi/com/orderdesk/ai/chat/ChatMemoryConfig.java) overrides the default and shrinks the window to the **last 10 messages** (5 user/assistant turns) backed by `JdbcChatMemoryRepository`:

```java
package com.maahi.com.orderdesk.ai.chat;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.memory.repository.jdbc.JdbcChatMemoryRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ChatMemoryConfig {
    @Bean
    ChatMemory chatMemory(JdbcChatMemoryRepository repository) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(repository)
                .maxMessages(10)
                .build();
    }
}
```

### 4.2 REST Endpoints (`MemoryChatController`)

In [`MemoryChatController`](src/main/java/com/maahi/com/orderdesk/controller/MemoryChatController.java), we inject `supportClient` (configured in [`ChatClientConfig`](src/main/java/com/maahi/com/orderdesk/ai/chat/ChatClientConfig.java))—without attaching memory to its `defaultAdvisors()` so stateless endpoints like `/api/v1/chat` continue to work without a conversation ID—and build a reusable `MessageChatMemoryAdvisor`:

```java
@RestController
@RequestMapping("/api/v1/memory")
@SuppressWarnings("deprecation")
public class MemoryChatController {
    private final ChatClient supportClient;
    private final ChatMemory chatMemory;
    private final MessageChatMemoryAdvisor chatMemoryAdvisor;

    public MemoryChatController(@Qualifier("supportClient") ChatClient supportClient, ChatMemory chatMemory) {
        this.supportClient = supportClient;
        this.chatMemory = chatMemory;
        this.chatMemoryAdvisor = MessageChatMemoryAdvisor.builder(chatMemory).build();
    }

    // Stateless baseline: does not attach chatMemoryAdvisor
    @GetMapping("/chat/{customer_id}")
    public ResponseEntity<String> chatNoMemory(
            @PathVariable("customer_id") String customer_id, @RequestParam("q") String question) {
        String response = supportClient
                .prompt()
                .user(spec -> spec.text("Question : {question} , customer_id : {customer_id}")
                        .param("question", question)
                        .param("customer_id", customer_id))
                .call()
                .content();
        return ResponseEntity.ok().body(response);
    }

    // Stateful chat: scopes memory per customer_id using ChatMemory.CONVERSATION_ID
    @PostMapping("/chat/{customer_id}")
    public ResponseEntity<String> chatWithInMemory(
            @PathVariable("customer_id") String customer_id, @RequestBody() String question) {
        String response = supportClient
                .prompt()
                .user(spec -> spec.text("Question : {question} , customer_id : {customer_id}")
                        .param("question", question)
                        .param("customer_id", customer_id))
                .advisors(advisorSpec ->
                        advisorSpec.advisors(chatMemoryAdvisor).param(ChatMemory.CONVERSATION_ID, customer_id))
                .call()
                .content();
        return ResponseEntity.ok().body(response);
    }

    // Inspect retained messages for a customer
    @GetMapping("/chat/history/{customer_id}")
    public ResponseEntity<List<String>> getChatHistory(@PathVariable("customer_id") String customer_id) {
        List<String> listOfConversations = chatMemory.get(customer_id).stream()
                .map(m -> m.getMessageType() + ": " + m.getText())
                .toList();
        return ResponseEntity.ok().body(listOfConversations);
    }

    // Check token usage for a request
    @GetMapping("/ask-with-usage")
    Map<String, Object> askWithUsage(@RequestParam String question) {
        ChatResponse response = supportClient.prompt().user(question).call().chatResponse();
        Usage usage = response.getMetadata().getUsage();
        return Map.of(
                "answer", response.getResult().getOutput().getText(),
                "promptTokens", usage.getPromptTokens(),
                "completionTokens", usage.getCompletionTokens());
    }
}
```

---

## 5. Testing with `curl` & Swagger UI

Start Ollama (`ollama run qwen2.5:3b`) and run `orderdesk` (`./mvnw spring-boot:run`), then open Swagger UI at `http://localhost:8080/swagger-ui/index.html` or run the following `curl` checks:

### 5.1 Verify Stateless vs. Stateful Memory (`priya`)

```bash
# 1. Stateless baseline (GET without memory advisor)
curl -G "http://localhost:8080/api/v1/memory/chat/priya" \
  --data-urlencode "q=Hi, I am Priya. My order number is ORD-1042."
curl -G "http://localhost:8080/api/v1/memory/chat/priya" \
  --data-urlencode "q=What is my order number?"
# -> Second call has no prior context.

# 2. Stateful memory (POST with MessageChatMemoryAdvisor + CONVERSATION_ID)
curl -X POST "http://localhost:8080/api/v1/memory/chat/priya" \
  -H "Content-Type: text/plain" \
  -d "Hi, I am Priya. My order number is ORD-1042."

curl -X POST "http://localhost:8080/api/v1/memory/chat/priya" \
  -H "Content-Type: text/plain" \
  -d "What is my order number?"
# -> Model recalls ORD-1042 from Priya's conversation history.
```

### 5.2 Verify Conversation Isolation (`rahul`) & Persistence Across Restarts

```bash
# Rahul has a separate conversation ID and cannot see Priya's order number
curl -X POST "http://localhost:8080/api/v1/memory/chat/rahul" \
  -H "Content-Type: text/plain" \
  -d "What is my order number?"

# Inspect stored history for Priya
curl "http://localhost:8080/api/v1/memory/chat/history/priya"
```

Stop and restart the Spring Boot app, then ask Priya's follow-up again—`MessageChatMemoryAdvisor` loads `ORD-1042` directly from `SPRING_AI_CHAT_MEMORY` in `./data/orderdesk`.

### 5.3 Verify the 10-Message Sliding Window (`anita`)

```bash
for i in 1 2 3 4 5 6; do
  curl -X POST "http://localhost:8080/api/v1/memory/chat/anita" \
    -H "Content-Type: text/plain" \
    -d "Note number $i: please remember the code A$i."
done

# 6 turns = 12 messages; maxMessages(10) retains only notes 2..6 (10 messages)
curl "http://localhost:8080/api/v1/memory/chat/history/anita"

curl -X POST "http://localhost:8080/api/v1/memory/chat/anita" \
  -H "Content-Type: text/plain" \
  -d "What was the code in note number 1?"
```

### 5.4 Inspect Token Usage

```bash
curl -G "http://localhost:8080/api/v1/memory/ask-with-usage" \
  --data-urlencode "question=What are your delivery charges?"
```

---

## 6. Session Notes & Q&A: `ChatMemory` Deprecation in Spring AI `2.1.0`

### Q: `ChatMemory` (and `MessageWindowChatMemory`, `JdbcChatMemoryRepository`, `MessageChatMemoryAdvisor`) are marked `@Deprecated(forRemoval = true)` in Spring AI `2.1.0`. What replaces them?

In **Spring AI 2.1.0**, the legacy `ChatMemory` API is deprecated and scheduled for removal in **Spring AI 3.0.0**. Its official replacement is **Session Memory** ([Session Memory docs](https://docs.spring.io/spring-ai/reference/api/session.html), [Chat Memory migration guide](https://docs.spring.io/spring-ai/reference/api/chat-memory.html#chat-memory-migration)).

Instead of storing a flat mutable list of messages per conversation ID, Session Memory records an **append-only log of `SessionEvent` items** and builds the prompt from a **turn-aware active view** (so compaction/windowing never splits a tool call from its result).

#### Old (`ChatMemory`) vs. New (`Session Memory`) Mapping

| Legacy `ChatMemory` API (Deprecated in `2.1.0`) | Replacement in **Session Memory** (`2.1.0+`) |
| --- | --- |
| `ChatMemory` (`get(id)`, `add(id, msgs)`, `clear(id)`) | `SessionService` (`getActiveMessages(id)`, `appendMessage(id, msg)`, `delete(id)`, `findOrCreate(id)`) |
| `MessageChatMemoryAdvisor.builder(chatMemory)` | `SessionAdvisors.builder(sessionService)` (from `spring-ai-session-advisor`, wiring `SessionTurnAdvisor` + `SessionMemoryAdvisor`) |
| `ChatMemory.CONVERSATION_ID` | `SessionAdvisors.session(id)` or `SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY` / `MemoryAdvisor.CONVERSATION_ID` (same `"chat_memory_conversation_id"` key; omitting it throws `IllegalStateException`) |
| `MessageWindowChatMemory.builder().maxMessages(10)` | `EventFilter.lastN(...)` on `SessionMemoryAdvisor`, or compaction on `SessionAdvisors`: `.compaction(new TurnCountTrigger(20), WindowCompactionStrategy.builder().lastTurns(10).build())` |
| `ChatMemoryRepository` / `InMemoryChatMemoryRepository` | `SessionRepository` / `InMemorySessionRepository` |
| `JdbcChatMemoryRepository` (`spring-ai-starter-model-chat-memory-repository-jdbc`) | `JdbcSessionRepository` (`spring-ai-starter-model-session-jdbc`) with `spring.ai.session.repository.jdbc.initialize-schema=always` |

#### Quick Code Comparison

```java
// Replacement (Session Memory in 2.1.0+)
ChatClient client = ChatClient.builder(chatModel)
        .defaultAdvisors(SessionAdvisors.builder(sessionService)
                .compaction(new TurnCountTrigger(20),
                        WindowCompactionStrategy.builder().lastTurns(10).build())
                .build())
        .build();

String reply = client.prompt()
        .user(question)
        .advisors(SessionAdvisors.session(customerId))
        .call()
        .content();
```

#### Important JDBC & Database Caveats (`OrderDesk` uses HSQLDB)
1. **Supported JDBC Dialects in `2.1.0`:** `JdbcSessionRepository` supports **PostgreSQL, MySQL, MariaDB, Microsoft SQL Server, and H2** out of the box.
2. **HSQLDB has no built-in Session dialect yet in `2.1.0`:** HSQLDB, Oracle, and SQLite dialects (plus Redis/MongoDB/Cassandra/Neo4j stores) do not have Session counterparts yet (planned before `3.0.0`). Migrating `OrderDesk` to `spring-ai-starter-model-session-jdbc` requires switching `hsqldb` to **H2** (`jdbc:h2:file:./data/orderdesk`) or PostgreSQL, or implementing a custom `JdbcSessionRepositoryDialect`.
3. **Separate Tables:** `SPRING_AI_CHAT_MEMORY` and Session Memory's tables (`AI_SESSION`, `AI_SESSION_INDEX`, `AI_SESSION_EVENT`) do not share schemas or migrate existing rows automatically.

---

## 7. Common Traps & Best Practices

1. **Missing `ChatMemory.CONVERSATION_ID`:** Attaching `MessageChatMemoryAdvisor` without `.param(ChatMemory.CONVERSATION_ID, ...)` throws `IllegalArgumentException: conversationId cannot be null`. Keep `supportClient` memory-free by default and attach the advisor per request only on memory-enabled routes.
2. **Authorizing Conversation IDs:** Reading `customer_id` directly from `/api/v1/memory/chat/{customer_id}` is fine for local demos, **never** in production. Always derive or verify conversation ownership on the server (e.g., from Spring Security's `Principal`).
3. **Avoid `$` in Prompt Templates (`{placeholder}` vs `${placeholder}`):** Spring AI `PromptTemplate` / `StringTemplate` uses `{placeholder}`, not `${placeholder}`. Writing `"Question : ${question}"` renders a literal `$` before the question value—always use `"{question}"`.
4. **JDBC Tool-Call Limitation (Legacy `JdbcChatMemoryRepository`):** `JdbcChatMemoryRepository` drops tool-call request and tool-response messages when persisting history. (`JdbcSessionRepository` in Session Memory preserves all message types.)
5. **HSQLDB File Lock Error:** File-based HSQLDB (`jdbc:hsqldb:file:./data/orderdesk`) allows only one JVM process at a time (`Database lock acquisition failure` on `orderdesk.lck`). Stop the running app before launching another instance, or use PostgreSQL/MySQL in multi-instance deployments.
6. **System Prompt Not Counted in `maxMessages`:** `supportClient`'s `defaultSystem(SUPPORT_RULES)` is applied freshly on every request and is not stored inside `SPRING_AI_CHAT_MEMORY`.

---

## 8. References

- [HowToDoInJava: Spring AI Chat Memory: Keep Conversation History](https://howtodoinjava.com/spring-ai/spring-ai-chat-memory/)
- [Spring AI Reference: Chat Memory & Migration](https://docs.spring.io/spring-ai/reference/api/chat-memory.html)
- [Spring AI Reference: Session Memory](https://docs.spring.io/spring-ai/reference/api/session.html)
- [Spring AI Reference: Advisors API](https://docs.spring.io/spring-ai/reference/api/advisors.html)
- [HSQLDB Documentation: Running and Using HyperSQL](https://hsqldb.org/doc/2.0/guide/running-chapt.html)
