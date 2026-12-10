# Building a Knowledge Assistant with Spring AI (`knowledge-base-starter`)

> **Status:** Core application code (`KnowledgeIndexService`, `KnowledgeAssistantService`, `OrderdeskApplication` CLI runner, and Markdown docs) is implemented and compiles cleanly (`./mvnw test-compile`). **Unit tests (`KnowledgeAssistantTest`) and live Ollama/PgVector runtime verification are pending** — see [Section 6: Pending Test Cases & Testing](#6-pending-test-cases--testing).

- **Tutorial Reference:** [HowToDoInJava — Building a Knowledge Assistant with Spring AI](https://howtodoinjava.com/spring-ai/ai-knowledge-assistant-spring-ai/)
- **Official Spring AI Docs:** [Retrieval Augmented Generation](https://docs.spring.io/spring-ai/reference/api/retrieval-augmented-generation.html) · [Vector Databases](https://docs.spring.io/spring-ai/reference/api/vectordbs.html)
- **Prerequisites & Earlier Sessions:**
  - Base setup (Maven, Ollama `qwen2.5:3b`, `application.yaml`): [`getting-started-withs-spring-ai-ollama-app/readme.md`](../getting-started-withs-spring-ai-ollama-app/readme.md)
  - `ChatClient` fluent API: [`spring-ai-chat-api-fluent-guide/readme.md`](../spring-ai-chat-api-fluent-guide/readme.md)
  - System prompts & templates: [`spring-ai-prompts-guide/readme.md`](../spring-ai-prompts-guide/readme.md)
  - Structured output (`record` responses): [`spring-ai-structured-output-guide/readme.md`](../spring-ai-structured-output-guide/readme.md)
  - Vector embeddings (`EmbeddingModel`, `nomic-embed-text`): [`spring-ai-vector-embedding-guide/readme.md`](../spring-ai-vector-embedding-guide/readme.md)
  - `VectorStore`, `SimpleVectorStore` & metadata filtering: [`spring-ai-vector-store-guide/readme.md`](../spring-ai-vector-store-guide/readme.md)
  - `PgVectorStore` PostgreSQL vector search & setup: [`spring-ai-pgvectorstore-guide/readme.md`](../spring-ai-pgvectorstore-guide/readme.md)
  - RAG Advisors (`QuestionAnswerAdvisor` & `RetrievalAugmentationAdvisor`): [`spring-ai-rag-advisors-guide/readme.md`](../spring-ai-rag-advisors-guide/readme.md)

---

## 1. Overview & Architecture

This application builds a focused **command-line RAG Knowledge Assistant** (`spring.application.name: knowledge-base-starter`, `spring.main.web-application-type: none`) that:

1. **Indexes team-scoped Markdown runbooks** into a `VectorStore` with `team` and `source` metadata, replacing any prior chunks for the same `(team, source)` pair.
2. **Filters retrieval by trusted team identity** *before* any document chunk reaches the LLM prompt.
3. **Skips LLM generation when retrieval is empty** (returns a deterministic no-evidence answer instead of letting the model guess).
4. **Returns supporting source passages** alongside the generated answer as pretty-printed JSON.

```text
Startup (CommandLineRunner demo)
   │
   ├──► KnowledgeIndexService.replace("engineering", "device-access.md", text)
   ├──► KnowledgeIndexService.replace("finance", "invoice-access.md", text)
   │        └─ TokenTextSplitter(chunkSize=300)
   │        └─ Deterministic UUID(team + "\n" + source + "\n" + i)
   │        └─ vectorStore.delete(team == X && source == Y)
   │        └─ vectorStore.add(chunks)
   │
   └──► KnowledgeAssistantService.ask(question, trustedTeam)
            └─ vectorStore.similaritySearch(topK=3, threshold=0.5, team == trustedTeam)
            │
            ├──[documents.isEmpty()]──► Return fixed fallback (NO ChatClient call)
            │
            └──[matches found]────────► Build context "[chunkId] source\ntext"
                                            └─ ChatClient prompt (system + user)
                                            └─ Return Answer(Text, sourceDetails)
```

> **Why explicit `VectorStore` + `ChatClient` instead of `QuestionAnswerAdvisor`?**
> Using `VectorStore.similaritySearch(...)` directly gives us explicit control over the empty-result short-circuit (skipping the LLM call entirely) and attaches retrieved `SourceDetails` directly to the returned `Answer` record for inspection and unit testing.

---

## 2. Dependencies & Configuration

### 2.1 Maven Dependencies ([`pom.xml`](pom.xml))

The project was cleaned up to remove unused WebMVC/Swagger UI and advisor modules so it runs cleanly as a non-web CLI knowledge-base starter (`<name>knowledge-base-starter</name>`):

```xml
<dependencies>
    <dependency>
        <groupId>org.springframework.ai</groupId>
        <artifactId>spring-ai-starter-vector-store-pgvector</artifactId>
    </dependency>
    <dependency>
        <groupId>org.postgresql</groupId>
        <artifactId>postgresql</artifactId>
        <scope>runtime</scope>
    </dependency>
    <dependency>
        <groupId>org.springframework.ai</groupId>
        <artifactId>spring-ai-vector-store</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.ai</groupId>
        <artifactId>spring-ai-starter-model-ollama</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-test</artifactId>
        <scope>test</scope>
    </dependency>
</dependencies>
```

### 2.2 Application Configuration ([`application.yaml`](src/main/resources/application.yaml))

```yaml
spring:
  application:
    name: knowledge-base-starter
  main:
    web-application-type: none
  ai:
    ollama:
      base-url: http://localhost:11434
      embedding:
        options:
          model: nomic-embed-text
      chat:
        options:
          model: qwen2.5:3b
          temperature: 0.2
    chat:
      retry:
        max-attempts: 1
    vectorstore:
      type: pgvector
      pgvector:
        initialize-schema: true
        dimensions: 768
        distance-type: COSINE_DISTANCE
        index-type: HNSW
  datasource:
    url: jdbc:postgresql://localhost:5432/orderdesk
    username: orderdesk
    password: orderdesk

app:
  team: engineering
  question: How do I restore VPN access after replacing my laptop?
```

- **Vector store portability:** By default `spring.ai.vectorstore.type: pgvector` uses PostgreSQL (`orderdesk` database). To switch to in-memory `SimpleVectorStore`, set `--spring.ai.vectorstore.type=simple`, which activates [`SimpleVectorStoreConfig`](src/main/java/com/maahi/com/orderdesk/ai/vectorstore/SimpleVectorStoreConfig.java).

---

## 3. Source Documents & Core Classes

### 3.1 Team Source Documents

1. **[`src/main/resources/docs/device-access.md`](src/main/resources/docs/device-access.md)** (`team = engineering`):
   ```markdown
   # Engineering device access

   After replacing a laptop, enroll the new device in the company portal.
   Then open an IT request to reset the VPN device registration.
   Do not share your recovery codes in the request.
   ```

2. **[`src/main/resources/docs/invoice-access.md`](src/main/resources/docs/invoice-access.md)** (`team = finance`):
   ```markdown
   # Finance invoice access

   Finance staff request invoice dashboard access through their team manager.
   The dashboard is not available to engineering staff.
   ```

### 3.2 Document Indexing ([`KnowledgeIndexService`](src/main/java/com/maahi/com/orderdesk/ai/etl/service/KnowledgeIndexService.java))

- Validates `team`, `source`, and `text` are non-blank.
- Splits text using `TokenTextSplitter.builder().withChunkSize(300).build()` with metadata `{team, source}`.
- Assigns deterministic UUIDs via `UUID.nameUUIDFromBytes((team + "\n" + source + "\n" + i).getBytes(StandardCharsets.UTF_8))`.
- Deletes previous chunks matching both `team` **and** `source` before calling `vectorStore.add(indexed)` so updating an engineering document never touches a finance document with the same filename.

### 3.3 Retrieval & Answer Generation ([`KnowledgeAssistantService`](src/main/java/com/maahi/com/orderdesk/service/KnowledgeAssistantService.java))

- Defines `record SourceDetails(String chunkId, String source, String text)` and `record Answer(String Text, List<SourceDetails> sourceDetails)`.
- Queries `VectorStore.similaritySearch(...)` with:
  - `topK(3)`
  - `similarityThreshold(0.5)`
  - `filterExpression(new FilterExpressionBuilder().eq("team", trustedTeam).build())`
- If `documents.isEmpty()`, returns `new Answer("I could not find this in the team's documents", List.of())` immediately **without calling the LLM**.
- Extracts metadata safely (`Optional.ofNullable(...).filter(String.class::isInstance)...`) and passes retrieved chunks into `ChatClient` with a system prompt instructing the model to treat passages strictly as reference data and refuse guessing.

### 3.4 CLI Runner ([`OrderdeskApplication`](src/main/java/com/maahi/com/orderdesk/OrderdeskApplication.java))

- Wires `CommandLineRunner demo(...)` to ingest `device-access.md` (`engineering`) and `invoice-access.md` (`finance`), call `assistant.ask(question, team)`, and pretty-print the `Answer` JSON via Jackson 3 (`tools.jackson.databind.json.JsonMapper`).

---

## 4. Running the CLI Application

Make sure PostgreSQL (`orderdesk` DB with `pgvector`) and Ollama (`ollama pull qwen2.5:3b` and `ollama pull nomic-embed-text`) are running:

```bash
# 1. Default run (app.team=engineering, VPN question)
./mvnw spring-boot:run

# 2. Out-of-scope question (returns fixed fallback when no chunks match)
./mvnw spring-boot:run -Dspring-boot.run.arguments="--app.question=What is on the cafeteria menu?"

# 3. Cross-team isolation check (engineering asking about finance invoice dashboard)
./mvnw spring-boot:run -Dspring-boot.run.arguments="--app.team=engineering --app.question=How do I access the invoice dashboard?"
```

> **Security Note:** In a real multi-user web app, `trustedTeam` must come from authenticated server-side identity/claims—never from user input or prompt text.

---

## 5. Session Notes & Q&A

### Q: What does the `@Bean CommandLineRunner demo(...)` method do?

A `CommandLineRunner` is a Spring Boot callback interface whose `run(String... args)` lambda executes **automatically right after the Spring application context finishes starting up** (after all beans like `VectorStore`, `KnowledgeIndexService`, and `KnowledgeAssistantService` are initialized).

Step-by-step, this bean runs a quick CLI demo of the Knowledge Assistant:

1. **Injects dependencies & config properties:**
   - `KnowledgeIndexService` & `KnowledgeAssistantService` — your ingestion and QA services.
   - `@Value("${app.team}")` & `@Value("${app.question}")` — reads `app.team` (e.g., `engineering`) and `app.question` from `application.yaml` / command-line args (`--app.question="..."`).
2. **Loads & indexes the two Markdown docs into `VectorStore`:**
   - `ClassPathResource("docs/device-access.md").getContentAsString(StandardCharsets.UTF_8)` reads the file from `src/main/resources/docs/` and calls `index.replace("engineering", "device-access.md", ...)` (chunks, replaces any old chunks for that `team` + `source`, embeds, and stores them).
   - Does the same for `"finance"` / `"invoice-access.md"`.
3. **Asks the question with team filtering:**
   - Calls `assistant.ask(question, team)`, which searches `VectorStore` filtered by `team == '<team>'` and sends matching chunks to the LLM.
4. **Prints pretty-printed JSON to the console:**
   - `JsonMapper.builder().build().writerWithDefaultPrettyPrinter().writeValueAsString(answer)` serializes the `Answer(Text, sourceDetails)` record into formatted JSON and prints it via `System.out.println(...)`.

> Because [`application.yaml`](src/main/resources/application.yaml#L4-L5) sets `spring.main.web-application-type: none` and WebMVC/Swagger were removed from [`pom.xml`](pom.xml), the application executes `CommandLineRunner` and exits automatically after printing the JSON response.

---

## 6. Pending: Test Cases & Testing

The following test cases and runtime verification steps from Section 4 & Section 5 of the tutorial are **pending** and will be completed in a follow-up session:

### 6.1 Pending Unit / Component Tests (`KnowledgeAssistantTest`)
- [ ] **Controlled test setup (`@BeforeEach`)**: Build an offline `SimpleVectorStore` backed by a deterministic `TestEmbeddingModel` (maps text containing `"vpn"` to `[1, 0]` and other text to `[0, 1]`) and a Mockito-mocked `ChatModel` wrapped in `ChatClient.builder(model)`.
- [ ] **`onlyTrustedTeamDocumentsReachTheModel()`**: Load matching VPN chunks for both `engineering` and `finance`; ask as `engineering`; capture `Prompt` with `ArgumentCaptor` and assert `"finance approval"` is excluded while `"device enrollment"` and source `engineering-vpn.md` are included.
- [ ] **`anotherTeamHasNoAccessToTheChunk()`**: Load only a `finance` VPN doc and ask as `engineering`; assert `sourceDetails` is empty and `verify(model, never()).call(any(Prompt.class))`.
- [ ] **`replacingDocumentRemovesOldText()`**: Call `KnowledgeIndexService.replace(...)` twice for the same `(team, source)` with updated text; assert `similaritySearch` finds only 1 chunk with the new text and none of the old text.
- [ ] **`noMatchingEvidenceSkipsGeneration()`**: Load an `engineering` VPN doc and ask an unrelated question (`"What is on the cafeteria menu?"`); assert `sourceDetails` is empty, `Text` contains `"could not find"`, and `verify(model, never()).call(any(Prompt.class))`.

### 6.2 Pending Runtime & Context Test Verification
- [ ] Execute `./mvnw spring-boot:run` against local Ollama (`qwen2.5:3b`, `nomic-embed-text`) and `PgVectorStore` (`orderdesk` DB) to verify end-to-end JSON output and check whether `similarityThreshold(0.5)` needs tuning for `nomic-embed-text` scores.
- [ ] Run `./mvnw test` (`OrderdeskApplicationTests` + new `KnowledgeAssistantTest`) and decide whether `OrderdeskApplicationTests` should disable or guard `CommandLineRunner` during `@SpringBootTest` when Postgres/Ollama aren't running.

---

## 7. References

- [HowToDoInJava: Building a Knowledge Assistant with Spring AI](https://howtodoinjava.com/spring-ai/ai-knowledge-assistant-spring-ai/)
- [Spring AI Reference: Retrieval Augmented Generation](https://docs.spring.io/spring-ai/reference/api/retrieval-augmented-generation.html)
- [Spring AI Reference: Vector Databases](https://docs.spring.io/spring-ai/reference/api/vectordbs.html)
