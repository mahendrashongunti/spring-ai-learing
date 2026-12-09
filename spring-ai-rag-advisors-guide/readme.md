# Spring AI RAG Advisors: `QuestionAnswerAdvisor` & `RetrievalAugmentationAdvisor` (`OrderDesk`)

- **Tutorial Reference:** [HowToDoInJava — Spring AI RAG Advisors: QuestionAnswer and Modular RAG](https://howtodoinjava.com/spring-ai/spring-ai-rag-advisors/)
- **Official Spring AI Docs:** [Retrieval Augmented Generation](https://docs.spring.io/spring-ai/reference/api/retrieval-augmented-generation.html) · [Advisors API](https://docs.spring.io/spring-ai/reference/api/advisors.html)
- **Prerequisites & Earlier Sessions:**
  - Base setup (Maven, Ollama `qwen2.5:3b`, `application.yaml`, Swagger UI): [`getting-started-withs-spring-ai-ollama-app/readme.md`](../getting-started-withs-spring-ai-ollama-app/readme.md)
  - `ChatClient` fluent API (`supportClient`, `summaryClient`): [`spring-ai-chat-api-fluent-guide/readme.md`](../spring-ai-chat-api-fluent-guide/readme.md)
  - System prompts, `.st` templates, and few-shot evaluation: [`spring-ai-prompts-guide/readme.md`](../spring-ai-prompts-guide/readme.md)
  - Structured output (`BeanOutputConverter`, records, lists, maps): [`spring-ai-structured-output-guide/readme.md`](../spring-ai-structured-output-guide/readme.md)
  - Streaming responses with Server-Sent Events: [`spring-ai-streaming-sse-guide/readme.md`](../spring-ai-streaming-sse-guide/readme.md)
  - Vector embeddings (`EmbeddingModel`, `nomic-embed-text`, cosine similarity): [`spring-ai-vector-embedding-guide/readme.md`](../spring-ai-vector-embedding-guide/readme.md)
  - `VectorStore`, `SimpleVectorStore`, ETL ingestion & metadata filtering: [`spring-ai-vector-store-guide/readme.md`](../spring-ai-vector-store-guide/readme.md)
  - `PgVectorStore` PostgreSQL vector search & setup: [`spring-ai-pgvectorstore-guide/readme.md`](../spring-ai-pgvectorstore-guide/readme.md)

---

## 1. How RAG Advisors Work in Spring AI

`supportClient` in [`ChatClientConfig`](src/main/java/com/maahi/com/orderdesk/ai/chat/ChatClientConfig.java) only has delivery rules in its system prompt—it does **not** know OrderDesk's return, warranty, or payment policies. Asking `/api/v1/chat/ask?question=How many days do I have to return a jacket?` causes the LLM to hallucinate (e.g., *"30 days"* instead of the actual **10 days**).

A **RAG Advisor** intercepts each `ChatClient` call and runs three stages automatically:
1. **Retrieve:** Embeds the query (`nomic-embed-text`) and searches the configured `VectorStore` (`PgVectorStore` or `SimpleVectorStore`).
2. **Augment:** Injects the matching policy sections (`Document`s) into the prompt alongside instructions to answer only from that context.
3. **Generate:** Sends the augmented prompt to the chat model (`qwen2.5:3b`) and returns both the answer and advisor context (`ChatClientResponse`).

```text
Customer Question
   │
   ├──► QuestionAnswerAdvisor
   │       └─ Search VectorStore directly with raw question (topK=3, threshold=0.5)
   │       └─ Inject {question_answer_context} template
   │       └─ Save retrieved docs in context[RETRIEVED_DOCUMENTS]
   │
   └──► RetrievalAugmentationAdvisor (Modular RAG)
           ├─ Pre-Retrieval: RewriteQueryTransformer (LLM condenses chatty query)
           ├─ Retrieval: VectorStoreDocumentRetriever (topK=3, threshold=0.5)
           └─ Augmentation: ContextualQueryAugmenter (allowEmptyContext=false)
           └─ Save retrieved docs in context[DOCUMENT_CONTEXT]
```

### Advisor Comparison

| Feature | `QuestionAnswerAdvisor` | `RetrievalAugmentationAdvisor` |
| --- | --- | --- |
| Maven artifact | `spring-ai-vector-store-advisor` | `spring-ai-rag` |
| Setup style | Single opinionated advisor | Modular pipeline (transformers, retriever, augmenter) |
| Query rewriting | No (searches raw user message) | Optional (e.g., `RewriteQueryTransformer`, `MultiQueryExpander`, `CompressionQueryTransformer`) |
| Empty-context handling | Uses default advice text | Explicit (`ContextualQueryAugmenter.allowEmptyContext(false)`) |
| Context key for sources | `QuestionAnswerAdvisor.RETRIEVED_DOCUMENTS` | `RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT` |
| Extra LLM call? | No | Yes (when `RewriteQueryTransformer` is enabled) |

---

## 2. Maven Dependencies & Configuration

### 2.1 Maven Dependencies ([`pom.xml`](pom.xml#L64-L71))

Add both advisor modules (versions managed by `spring-ai-bom` `2.1.0`):

```xml
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-rag</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-vector-store-advisor</artifactId>
</dependency>
```

### 2.2 Vector Store & Observability ([`SimpleVectorStoreConfig`](src/main/java/com/maahi/com/orderdesk/ai/vectorstore/SimpleVectorStoreConfig.java))

Both advisors depend only on `VectorStore`. In this project:
- When `spring.ai.vectorstore.type: pgvector` (default in [`application.yaml`](src/main/resources/application.yaml#L18-L24)), Spring AI auto-configures `PgVectorStore`.
- When `spring.ai.vectorstore.type: simple`, [`SimpleVectorStoreConfig`](src/main/java/com/maahi/com/orderdesk/ai/vectorstore/SimpleVectorStoreConfig.java#L19-L28) builds `SimpleVectorStore` and wires Micrometer observability safely:

```java
@Bean
VectorStore vectorStore(EmbeddingModel embeddingModel, ObjectProvider<ObservationRegistry> observationRegistry) {
    SimpleVectorStore store = SimpleVectorStore.builder(embeddingModel)
            .observationRegistry(observationRegistry.getIfUnique(() -> ObservationRegistry.NOOP))
            .build();
    if (STORE_FILE.exists()) {
        store.load(STORE_FILE);
    }
    return store;
}
```

---

## 3. Configuring Both RAG Advisors ([`RagConfig`](src/main/java/com/maahi/com/orderdesk/ai/rag/RagConfig.java))

[`RagConfig`](src/main/java/com/maahi/com/orderdesk/ai/rag/RagConfig.java) defines two advisor beans so individual endpoints can opt in per request without forcing RAG onto greetings or non-policy endpoints:

```java
@Configuration
public class RagConfig {

    @Bean
    QuestionAnswerAdvisor questionAnswerAdvisor(VectorStore vectorStore) {
        return QuestionAnswerAdvisor.builder(vectorStore)
                .searchRequest(
                        SearchRequest.builder().topK(3).similarityThreshold(0.5).build())
                .build();
    }

    @Bean
    RetrievalAugmentationAdvisor retrievalAugmentationAdvisor(VectorStore vectorStore, ChatClient.Builder builder) {
        return RetrievalAugmentationAdvisor.builder()
                .queryTransformers(RewriteQueryTransformer.builder()
                        .chatClientBuilder(builder.build().mutate())
                        .build())
                .documentRetriever(VectorStoreDocumentRetriever.builder()
                        .vectorStore(vectorStore)
                        .topK(3)
                        .similarityThreshold(0.5)
                        .build())
                .queryAugmenter(ContextualQueryAugmenter.builder()
                        .allowEmptyContext(false)
                        .build())
                .build();
    }
}
```

### Key Configuration Details
- **`topK(3)` & `similarityThreshold(0.5)`**: Caps retrieved chunks at 3 and filters out unrelated sections (which typically score around `~0.42–0.48` with `nomic-embed-text`).
- **`RewriteQueryTransformer`**: Uses a clean `ChatClient.Builder` (without `supportClient`'s store rules) to turn noisy customer messages (*"the size is wrong and my wife says the colour is ugly..."*) into focused search queries before embedding lookup.
- **`ContextualQueryAugmenter.allowEmptyContext(false)`**: Prevents ungrounded answers when no chunks pass `similarityThreshold(0.5)` by prompting the model to inform the user it cannot answer.

---

## 4. `RagController` Endpoints (`/api/v1/rag-advisors`)

[`RagController`](src/main/java/com/maahi/com/orderdesk/controller/RagController.java) exposes two endpoints under `/api/v1/rag-advisors`:

- **`GET /api/v1/rag-advisors/rag/qa?question=...`** — attaches `QuestionAnswerAdvisor` per request and extracts `QuestionAnswerAdvisor.RETRIEVED_DOCUMENTS`.
- **`GET /api/v1/rag-advisors/rag/ra?question=...`** — attaches `RetrievalAugmentationAdvisor` per request and extracts `RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT`.

### Null-Safe & Type-Safe Extraction in `RagController`

Instead of chaining raw getters or using an unchecked `(List<Document>)` cast:
1. **Nested answer extraction (`Optional` chain):**
   ```java
   private static @Nullable String getAnswer(ChatClientResponse chatClientResponse) {
       return Optional.ofNullable(chatClientResponse)
               .map(ChatClientResponse::chatResponse)
               .map(ChatResponse::getResult)
               .map(Generation::getOutput)
               .map(AbstractMessage::getText)
               .orElse(null);
   }
   ```
2. **Type-safe context extraction (`instanceof List<?>` + element cast):**
   ```java
   private static List<Document> extractDocuments(ChatClientResponse response, String contextKey) {
       if (Optional.ofNullable(response)
                       .map(ChatClientResponse::context)
                       .orElseGet(Map::of)
                       .get(contextKey)
               instanceof List<?> rawList)
           return rawList.stream()
                   .filter(Document.class::isInstance)
                   .map(Document.class::cast)
                   .toList();
       return List.of();
   }
   ```

---

## 5. Testing with `curl` & Swagger UI

Ensure PostgreSQL (`orderdesk`) and Ollama (`qwen2.5:3b`, `nomic-embed-text`) are running, start the app (`./mvnw spring-boot:run`), and ingest the policies first if your vector store is empty:

```bash
# 1. Ingest policy files (16 sections)
curl -X POST http://localhost:8080/api/v1/ingest/policy

# 2. Baseline without RAG (hallucinates "30 days")
curl -G "http://localhost:8080/api/v1/chat/ask" \
  --data-urlencode "question=How many days do I have to return a jacket?"

# 3. Simple RAG with QuestionAnswerAdvisor (returns "10 days" + sources)
curl -G "http://localhost:8080/api/v1/rag-advisors/rag/qa" \
  --data-urlencode "question=How many days do I have to return a jacket?"

# 4. Modular RAG with RetrievalAugmentationAdvisor (rewrites chatty queries)
curl -G "http://localhost:8080/api/v1/rag-advisors/rag/ra" \
  --data-urlencode "question=Hi! I bought a jacket last Monday but the size is wrong and the colour is ugly. How long do I have?"

# 5. Out-of-scope query (threshold=0.5 drops all chunks -> empty sources[])
curl -G "http://localhost:8080/api/v1/rag-advisors/rag/ra" \
  --data-urlencode "question=Do you sell pizza?"
```

### Prompt Templates Built by Each Advisor
- **`QuestionAnswerAdvisor` default template** appends retrieved documents to the user message via `{question_answer_context}` wrapped in `---------------------` lines and instructs the model not to use prior knowledge.
- **`ContextualQueryAugmenter` default template** formats `{context}` and `{query}`, plus forbids phrases like *"Based on the context..."* (producing more concise replies). When empty (`allowEmptyContext(false)`), it substitutes: *"The user query is outside your knowledge base. Politely inform the user that you can't answer it."*
- Both support `.promptTemplate(...)` on their builders for custom templates.

---

## 6. Session Notes & Q&A

### Q: How to safely extract nested getters (`chatClientResponse.chatResponse().getResult().getOutput().getText()`) with a default instead of `NullPointerException`?

`Objects.requireNonNull(...)` throws eagerly on `null`, and `Objects.requireNonNullElse(...)` only guards a single final value—not intermediate calls. Use an **`Optional` chain** (as implemented in [`RagController.RagAnswer.getAnswer`](src/main/java/com/maahi/com/orderdesk/controller/RagController.java#L83-L90)):

```java
String answer = Optional.ofNullable(chatClientResponse)
        .map(ChatClientResponse::chatResponse)
        .map(ChatResponse::getResult)
        .map(Generation::getOutput)
        .map(AbstractMessage::getText)
        .orElse("No answer available");
```
Add `.filter(s -> !s.isBlank())` before `.orElse(...)` if blank responses should also fall back to the default.

---

### Q: How to safely cast `chatClientResponse.context().get(QuestionAnswerAdvisor.RETRIEVED_DOCUMENTS)` to `List<Document>` without unchecked warnings?

Because `context()` is `Map<String, Object>` and Java erases generic types at runtime (`instanceof List<Document>` is illegal), check `instanceof List<?>` and cast each element with `Document.class::cast` (implemented in [`RagController.extractDocuments`](src/main/java/com/maahi/com/orderdesk/controller/RagController.java#L93-L104)):

```java
private static List<Document> extractDocuments(ChatClientResponse response, String contextKey) {
    if (Optional.ofNullable(response)
                    .map(ChatClientResponse::context)
                    .orElseGet(Map::of)
                    .get(contextKey)
            instanceof List<?> rawList)
        return rawList.stream()
                .filter(Document.class::isInstance)
                .map(Document.class::cast)
                .toList();
    return List.of();
}
```
This eliminates `@SuppressWarnings("unchecked")`, `NullPointerException`, and `ClassCastException`.

---

### Q: How can I see the exact augmented prompt built by `QuestionAnswerAdvisor` / `RetrievalAugmentationAdvisor`?

In the HowToDoInJava article ("Step 4"), the templates shown are Spring AI's built-in defaults from source/docs (`QuestionAnswerAdvisor.DEFAULT_USER_TEXT_ADVISE` and `ContextualQueryAugmenter.DEFAULT_PROMPT_TEMPLATE`). To inspect the live prompt in `OrderDesk`:
1. **Use `SimpleLoggerAdvisor` (easiest):** Pass `new SimpleLoggerAdvisor()` *after* your RAG advisor (with `logging.level.org.springframework.ai.chat.client.advisor: DEBUG` already set in [`application.yaml`](src/main/resources/application.yaml#L38-L40)):
   ```java
   supportClient.prompt()
           .advisors(questionAnswerAdvisor, new SimpleLoggerAdvisor())
           .user(question)
           .call()
           .chatClientResponse();
   ```
2. **HTTP Wire Logs:** Enable `logging.level.org.springframework.web.client: DEBUG` to see the JSON sent to Ollama (`POST /api/chat`).
3. **IDE Debugger:** Set a breakpoint in `QuestionAnswerAdvisor.before(...)` or `ContextualQueryAugmenter.augment(...)`.

---

### Q: What does `ObjectProvider<ObservationRegistry>` observability mean in [`SimpleVectorStoreConfig`](src/main/java/com/maahi/com/orderdesk/ai/vectorstore/SimpleVectorStoreConfig.java#L20-L23)?

- **`ObservationRegistry`** is Micrometer's unified API in Spring Boot for **metrics** (latency timers, request counts) and **distributed tracing** (OpenTelemetry/Zipkin spans) around vector store operations (`add`, `delete`, `similaritySearch`).
- **`observationRegistry.getIfUnique(() -> ObservationRegistry.NOOP)`** lets the app use the real registry automatically when `spring-boot-starter-actuator` / tracing is present, and safely fall back to a zero-overhead no-op registry (`NOOP`) when Actuator is absent. *(When `spring.ai.vectorstore.type: pgvector`, Spring AI's `PgVectorStore` auto-configuration wires `ObjectProvider<ObservationRegistry>` automatically.)*

---

### Q: When using `pgvector`, where is observability stored in PostgreSQL?

**It isn't stored in PostgreSQL at all.** PostgreSQL (`public.vector_store`) only stores your document rows (`id`, `content`, `metadata`, `embedding`).

Observability (`ObservationRegistry`) lives inside **Micrometer in the Spring Boot application** and goes wherever you configure it:
- **No Actuator / tracing dependencies (current `orderdesk` setup):** Uses `ObservationRegistry.NOOP` — nothing is stored anywhere.
- **With `spring-boot-starter-actuator` (+ optional Prometheus):** Metrics (`gen_ai.*`, `spring.ai.vectorstore.*` timers/counters) are kept in **JVM memory** and exposed over HTTP at `/actuator/metrics` or `/actuator/prometheus`.
- **With Micrometer Tracing (OpenTelemetry / Zipkin / Grafana Tempo):** Trace spans are shipped out-of-process to your tracing backend, never written to `pgvector` tables.

---

## 7. Common Traps & Best Practices

1. **`similarityThreshold` Too High Drops Valid Policies:** Setting threshold to `0.7` drops `"Return window"` (which scored `0.667` for *"How many days do I have to send back a jacket?"*). Tune thresholds using real customer wording via `/api/v1/policy/search`.
2. **LLM Hallucinations / Instruction Drift:** System instructions (*"answer only from context"*) are guidance, not a hard boundary. Returning `sources` alongside `answer` lets users and reviewers verify claims.
3. **Extra Latency from `RewriteQueryTransformer`:** Query rewriting runs an extra `ChatModel` call on every request before retrieval—keep it when evaluation shows better retrieval on noisy/chatty queries.
4. **Per-Request `.advisors(...)` vs. `defaultAdvisors(...)`:** Adding RAG via `.defaultAdvisors(...)` on `ChatClient.Builder` triggers vector search on *every* prompt (including greetings). Attach RAG advisors per request on policy/QA endpoints.
5. **Filtering Per Request:** Pass `QuestionAnswerAdvisor.FILTER_EXPRESSION` via `.advisors(a -> a.param(...))` or configure `filterExpression(...)` on `VectorStoreDocumentRetriever`.
6. **RAG + Memory & Streaming:** Combine RAG advisors with `MessageChatMemoryAdvisor` (plus `CompressionQueryTransformer` for follow-up questions) and `.stream()` (retrieval runs before the first token arrives).

---

## 8. References

- [HowToDoInJava: Spring AI RAG Advisors: QuestionAnswer and Modular RAG](https://howtodoinjava.com/spring-ai/spring-ai-rag-advisors/)
- [Spring AI Reference: Retrieval Augmented Generation](https://docs.spring.io/spring-ai/reference/api/retrieval-augmented-generation.html)
- [Spring AI Reference: Advisors API](https://docs.spring.io/spring-ai/reference/api/advisors.html)
- [HowToDoInJava: RAG Explained for Java Developers](https://howtodoinjava.com/ai/rag-explained-java-developers/)
