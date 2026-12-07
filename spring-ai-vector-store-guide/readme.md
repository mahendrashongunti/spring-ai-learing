# Spring AI `VectorStore`: `SimpleVectorStore` & ChromaDB Guide (`OrderDesk`)

- **Tutorial Reference:** [HowToDoInJava — Spring AI VectorStore Example: SimpleVectorStore and ChromaDB](https://howtodoinjava.com/spring-ai/vector-store-example/)
- **Official Spring AI Docs:** [Vector Databases API](https://docs.spring.io/spring-ai/reference/api/vectordbs.html) · [Chroma Vector Store](https://docs.spring.io/spring-ai/reference/api/vectordbs/chroma.html)
- **Prerequisites & Earlier Sessions:**
  - Base setup (Maven, Ollama `qwen2.5:3b`, `application.yaml`, Swagger UI): [`getting-started-withs-spring-ai-ollama-app/readme.md`](../getting-started-withs-spring-ai-ollama-app/readme.md)
  - `ChatClient` fluent API (`supportClient`, `summaryClient`): [`spring-ai-chat-api-fluent-guide/readme.md`](../spring-ai-chat-api-fluent-guide/readme.md)
  - System prompts, `.st` templates, and few-shot evaluation: [`spring-ai-prompts-guide/readme.md`](../spring-ai-prompts-guide/readme.md)
  - Structured output (`BeanOutputConverter`, records, lists, maps): [`spring-ai-structured-output-guide/readme.md`](../spring-ai-structured-output-guide/readme.md)
  - Streaming responses with Server-Sent Events: [`spring-ai-streaming-sse-guide/readme.md`](../spring-ai-streaming-sse-guide/readme.md)
  - Vector embeddings (`EmbeddingModel`, `nomic-embed-text`, cosine similarity): [`spring-ai-vector-embedding-guide/readme.md`](../spring-ai-vector-embedding-guide/readme.md)

---

## 1. What Does a `VectorStore` Do?

Instead of re-embedding every policy sentence on every HTTP request (as in `EmbeddingController`), a **`VectorStore`** embeds documents **once** during ingestion and stores three things together:
1. **Text content** (`Document`) — the chunk of knowledge (for example, a Markdown policy section).
2. **Metadata** — structured key-value pairs (such as `topic=returns`, `source=returns.md`, `title=Return window`) used for SQL-like filtering (`WHERE`-style expressions).
3. **Embedding vector** — the `float[]` produced by `EmbeddingModel` (`nomic-embed-text` -> 768 floats).

When a query arrives, `VectorStore.similaritySearch(SearchRequest)` embeds the query with the same `EmbeddingModel`, applies any metadata filter expression, ranks candidate documents by vector similarity, and filters by `topK` and `similarityThreshold`.

```text
Ingestion (once / on update):
  policies/*.md ─► MarkdownDocumentReader ─► Prepend title + TokenTextSplitter
        ─► VectorStore.delete("topic == '...'") ─► VectorStore.add(chunks)
                                                        │ (embeds via nomic-embed-text)
                                                        ▼
                                       SimpleVectorStore (./data/simple_vectore_store.json)
                                       or external DB (e.g., ChromaDB / PgVector)

Search (per user request):
  GET /api/v1/policy/search?q=...&top=4&threshold=0.0&topic=...
        ─► SearchRequest + FilterExpressionBuilder ─► VectorStore.similaritySearch(...)
                                                        ▼
                                           List<SearchHit(score, topic, text)>
```

### Key Spring AI `VectorStore` Terms & Methods
- **`Document`**: Holds `id`, `text`, `metadata`, and (on search results) retrieval `score`.
- **`topK`**: Maximum number of nearest documents to return.
- **`similarityThreshold`**: Minimum score (`0.0` to `1.0`) a result must meet; candidates below it are dropped.
- **Main `VectorStore` methods**:
  - `add(List<Document>)` — embeds and stores documents.
  - `delete(String filterExpression)` / `delete(List<String> idList)` — deletes old chunks before re-ingesting.
  - `similaritySearch(SearchRequest)` — embeds the query and retrieves matching documents.

---

## 2. Dependencies & Configuration (`SimpleVectorStore`)

### 2.1 Maven Dependencies ([`pom.xml`](pom.xml#L43-L54))

Add the Markdown document reader and core vector store modules (versions are managed by `spring-ai-bom` `2.1.0`):

```xml
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-markdown-document-reader</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-vector-store</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-starter-model-ollama</artifactId>
</dependency>
```

### 2.2 Application Properties ([`application.yaml`](src/main/resources/application.yaml))

Ensure Ollama has `nomic-embed-text` pulled (`ollama pull nomic-embed-text`), then configure both the embedding model and the vector store type:

```yaml
spring:
  application:
    name: orderdesk
  ai:
    ollama:
      base-url: http://localhost:11434
      ## Embedding model for RAG (ollama pull nomic-embed-text)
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
      type: simple
```

Setting `spring.ai.vectorstore.type: simple` activates [`SimpleVectorStoreConfig`](src/main/java/com/maahi/com/orderdesk/ai/vectorstore/SimpleVectorStoreConfig.java) while keeping database-specific Spring AI vector store auto-configurations disabled.

### 2.3 Policy Knowledge Base (`src/main/resources/policies/`)

OrderDesk stores 4 policy Markdown files (16 `##` sections total):
- [`payments.md`](src/main/resources/policies/payments.md) — Payment methods, Cash on delivery, EMI, Failed payments
- [`returns.md`](src/main/resources/policies/returns.md) — Return window, Damaged or wrong items, Items you cannot return, Refunds
- [`shipping.md`](src/main/resources/policies/shipping.md) — Where we deliver, Delivery time, Delivery charges, Express delivery
- [`warranty.md`](src/main/resources/policies/warranty.md) — Standard warranty, OrderDesk Care, What the warranty does not cover, How to claim

---

## 3. Implementation in `OrderDesk`

### 3.1 `SimpleVectorStoreConfig`

[`SimpleVectorStoreConfig`](src/main/java/com/maahi/com/orderdesk/ai/vectorstore/SimpleVectorStoreConfig.java) creates an in-memory `SimpleVectorStore` backed by `./data/simple_vectore_store.json` so vectors survive restarts:

```java
@Configuration
@ConditionalOnProperty(name = "spring.ai.vectorstore.type", havingValue = "simple")
public class SimpleVectorStoreConfig {
    public static final File STORE_FILE = new File("./data/simple_vectore_store.json");

    @Bean
    SimpleVectorStore simpleVStore(EmbeddingModel embeddingModel) {
        SimpleVectorStore store = SimpleVectorStore.builder(embeddingModel).build();
        if (STORE_FILE.exists()) {
            store.load(STORE_FILE);
        }
        return store;
    }
}
```

### 3.2 ETL Ingestion (`PolicyIngestionService` & `IngestController`)

[`PolicyIngestionService`](src/main/java/com/maahi/com/orderdesk/ai/etl/service/PolicyIngestionService.java) implements an **Extract -> Transform -> Load** pipeline:

1. **Extract**: Resolves `classpath:policies/*md`, attaches `topic` (filename without `.md`) and `source` metadata via `MarkdownDocumentReaderConfig`, and splits each `##` section into a `Document` using `MarkdownDocumentReader`.
2. **Transform**:
   - Prepends `d.getMetadata().get("title") + "\n"` to each section's text because `MarkdownDocumentReader` stores headings in metadata rather than body text, ensuring the heading is embedded too.
   - Applies `TokenTextSplitter.builder().withChunkSize(300).build()` so larger sections stay within embedding model token limits.
3. **Load**: Deletes existing chunks per topic (`simpleVStore.delete("topic == '" + topic + "'")`) to keep re-ingestion idempotent, calls `simpleVStore.add(chunks)`, and persists to `./data/simple_vectore_store.json`.

[`IngestController`](src/main/java/com/maahi/com/orderdesk/controller/IngestController.java) exposes the trigger endpoint:

- **`POST /api/v1/ingest/policy`** -> returns `IngestResult(files, sections, chunks, millis)`.

### 3.3 Semantic Search & Metadata Filtering (`PolicySearchController`)

[`PolicySearchController`](src/main/java/com/maahi/com/orderdesk/controller/PolicySearchController.java) exposes **`GET /api/v1/policy/search`**:

```java
@GetMapping("/search")
ResponseEntity<List<SearchHit>> search(
        @RequestParam("q") String question,
        @RequestParam(value = "top", defaultValue = "4") int topK,
        @RequestParam(defaultValue = "0.0") double threshold,
        @RequestParam(required = false) String topic)
```

Key design details:
- Uses `FilterExpressionBuilder().eq("topic", topic).build()` instead of string concatenation so user input can never alter filter syntax (preventing filter-injection bugs like `warranty' || topic != 'x`).
- Uses `SearchRequest.builder().query(question).topK(topK).similarityThreshold(threshold).filterExpression(expression).build()`.
- Calls `vectorStore.similaritySearch(searchRequest)` and rounds scores to 3 decimal places (`SearchHit(score, topic, text)`).

---

## 4. Testing with `curl` & Swagger UI

Start Ollama, launch the application (`./mvnw spring-boot:run`), and open Swagger UI at `http://localhost:8080/swagger-ui/index.html` or run `curl`:

### 4.1 Ingest Policy Documents

```bash
curl -X POST http://localhost:8080/api/v1/ingest/policy
```

**Sample Response:**
```json
{
  "files": 4,
  "sections": 16,
  "chunks": 16,
  "millis": 3127
}
```

Calling `POST /api/v1/ingest/policy` a second time still leaves 16 chunks in `./data/simple_vectore_store.json` because old chunks for each `topic` are deleted before re-adding.

### 4.2 Semantic Search (Without Exact Keywords)

```bash
curl -G "http://localhost:8080/api/v1/policy/search" \
  --data-urlencode "q=How many days do I have to send back a jacket?" \
  --data-urlencode "top=3"
```

**Sample Response:**
```json
[
  {
    "score": 0.667,
    "topic": "returns",
    "text": "Return window\nYou can return most items within 10 days of delivery. The item must be unused and in its original box with all tags."
  },
  {
    "score": 0.644,
    "topic": "returns",
    "text": "Refunds\nRefunds go back to the original payment method within 5 to 7 working days after we receive the item. If you choose store credit instead, it is added to your OrderDesk wallet at once."
  },
  {
    "score": 0.607,
    "topic": "returns",
    "text": "Damaged or wrong items\nIf an item arrives damaged or is not what you ordered, report it within 48 hours of delivery. Upload a photo of the item and the parcel on the order page. We send a replacement or give a full refund, and you do not pay for the return pickup."
  }
]
```

### 4.3 Filter by Metadata (`topic`)

```bash
curl -G "http://localhost:8080/api/v1/policy/search" \
  --data-urlencode "q=How long does it take?" \
  --data-urlencode "topic=warranty"
```

Returns only sections where metadata `topic == 'warranty'` (avoiding unrelated delivery or refund timelines).

### 4.4 Filter Out Irrelevant Queries with `threshold`

```bash
curl -G "http://localhost:8080/api/v1/policy/search" \
  --data-urlencode "q=Do you sell pizza?" \
  --data-urlencode "threshold=0.5"
```

Returns `[]` because no stored policy chunk reaches a `0.5` similarity score.

---

## 5. Switching to ChromaDB (Reference Guide)

`SimpleVectorStore` holds all vectors in process memory and persists to a local JSON file—great for learning and single-instance tests, but **not** suited for large datasets or multiple app instances. Moving to an external vector database like **ChromaDB** keeps your search and ingestion logic behind the same `VectorStore` interface.

> **Code Note for `OrderDesk`:** In the current `SimpleVectorStore` sandbox, [`PolicyIngestionService`](src/main/java/com/maahi/com/orderdesk/ai/etl/service/PolicyIngestionService.java) and [`PolicySearchController`](src/main/java/com/maahi/com/orderdesk/controller/PolicySearchController.java) inject `@Qualifier("simpleVStore")`. To run the same classes against ChromaDB (or PgVector), inject the `VectorStore` interface **without** `@Qualifier("simpleVStore")`, and guard file saving with `if (vectorStore instanceof SimpleVectorStore simple) { ... }`.

### 5.1 Start ChromaDB in Docker

```bash
docker run -d --name chroma -p 8000:8000 -v ./chroma-data:/data chromadb/chroma
curl http://localhost:8000/api/v2/version
```

- `-v ./chroma-data:/data` ensures collections persist on disk across `docker rm` / container upgrades.

### 5.2 Add the Chroma Starter Dependency

```xml
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-starter-vector-store-chroma</artifactId>
</dependency>
```

### 5.3 Add a `chroma` Spring Profile (`src/main/resources/application-chroma.yaml`)

```yaml
spring:
  ai:
    vectorstore:
      type: chroma
      chroma:
        client:
          host: http://localhost
          port: 8000
        collection-name: orderdesk_policies
        initialize-schema: true
```

- `spring.ai.vectorstore.type: chroma` enables `ChromaVectorStore` auto-configuration and disables [`SimpleVectorStoreConfig`](src/main/java/com/maahi/com/orderdesk/ai/vectorstore/SimpleVectorStoreConfig.java).
- `initialize-schema: true` allows Spring AI to create the `orderdesk_policies` collection automatically if missing (off by default).

### 5.4 Run & Inspect ChromaDB Collections

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=chroma
```

Spring AI does **not** use Chroma's `default_tenant` / `default_database` by default—it creates `SpringAiTenant` and `SpringAiDatabase` (customizable via `spring.ai.vectorstore.chroma.tenant-name` and `database-name`). Inspect collections via Chroma's REST API:

```bash
curl http://localhost:8000/api/v2/tenants/SpringAiTenant/databases/SpringAiDatabase/collections
```

The collection shows dimension `768` (matching `nomic-embed-text`) and distance metric `hnsw:space: cosine`.

### 5.5 `SimpleVectorStore` vs. ChromaDB at a Glance

| Aspect | `SimpleVectorStore` | `ChromaVectorStore` |
| --- | --- | --- |
| Storage | In-memory `Map` + local JSON file | External Chroma server (`:8000`) + HNSW index |
| Shared across app instances | No | Yes |
| Persistence | Manual `save()` / `load()` | Automatic in Chroma data volume |
| Embedding computation | Local `EmbeddingModel` (`OllamaEmbeddingModel`) | Still computed by Spring AI `EmbeddingModel` |
| Best use case | Local dev, unit tests, small datasets | Persistent multi-instance / larger RAG workloads |

---

## 6. Common Traps & Best Practices

1. **Embedding Model Changes Break Existing Collections (`768` vs `384`):** Vector stores lock a collection's dimension on first insert (`768` for `nomic-embed-text`). Switching to another model (like `all-minilm`, `384` dims) throws `400 Bad Request: Collection expecting embedding with dimension of 768, got 384`. Use a fresh `collection-name` (or wipe and re-ingest all documents).
2. **Never Concatenate User Input into Filter Strings:** Use `FilterExpressionBuilder` for user-supplied parameters (`topic`), never raw strings like `"topic == '" + userInput + "'"` (vulnerable to filter injection).
3. **Chroma Must Be Running Before App Startup:** `ChromaVectorStore` checks/initializes the collection on startup; if Chroma is stopped, startup fails with `Connection refused: localhost/127.0.0.1:8000`.
4. **Looking in the Wrong Chroma Tenant/Database:** Chroma CLI/tools inspect `default_tenant`/`default_database`, whereas Spring AI writes to `SpringAiTenant`/`SpringAiDatabase` unless overridden.
5. **Re-tune `similarityThreshold` When Changing Stores or Models:** Different stores and distance metrics can normalize scores differently; test known hits and non-matches (such as *"Do you sell pizza?"*) after switching stores.
6. **Keep `./data/` Out of Git:** Generated files such as `./data/simple_vectore_store.json` should stay in `.gitignore` rather than being committed.

---

## 7. References

- [HowToDoInJava: Spring AI VectorStore Example: SimpleVectorStore and ChromaDB](https://howtodoinjava.com/spring-ai/vector-store-example/)
- [Spring AI Reference: Vector Databases](https://docs.spring.io/spring-ai/reference/api/vectordbs.html)
- [Spring AI Reference: Chroma](https://docs.spring.io/spring-ai/reference/api/vectordbs/chroma.html)
- [Chroma Documentation](https://docs.trychroma.com/)
