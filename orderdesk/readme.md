# Spring AI `PgVectorStore`: PostgreSQL Vector Search (`OrderDesk`)

- **Tutorial Reference:** [HowToDoInJava — Spring AI PgVector Store Example: PostgreSQL Vector Search](https://howtodoinjava.com/spring-ai/spring-ai-pgvectorstore-example/)
- **Official Spring AI Docs:** [PGvector Store Reference](https://docs.spring.io/spring-ai/reference/api/vectordbs/pgvector.html) · [Vector Databases API](https://docs.spring.io/spring-ai/reference/api/vectordbs.html)
- **Prerequisites & Earlier Sessions:**
  - Base setup (Maven, Ollama `qwen2.5:3b`, `application.yaml`, Swagger UI): [`getting-started-withs-spring-ai-ollama-app/readme.md`](../getting-started-withs-spring-ai-ollama-app/readme.md)
  - `ChatClient` fluent API (`supportClient`, `summaryClient`): [`spring-ai-chat-api-fluent-guide/readme.md`](../spring-ai-chat-api-fluent-guide/readme.md)
  - System prompts, `.st` templates, and few-shot evaluation: [`spring-ai-prompts-guide/readme.md`](../spring-ai-prompts-guide/readme.md)
  - Structured output (`BeanOutputConverter`, records, lists, maps): [`spring-ai-structured-output-guide/readme.md`](../spring-ai-structured-output-guide/readme.md)
  - Streaming responses with Server-Sent Events: [`spring-ai-streaming-sse-guide/readme.md`](../spring-ai-streaming-sse-guide/readme.md)
  - Vector embeddings (`EmbeddingModel`, `nomic-embed-text`, cosine similarity): [`spring-ai-vector-embedding-guide/readme.md`](../spring-ai-vector-embedding-guide/readme.md)
  - `VectorStore`, `SimpleVectorStore`, ETL ingestion & metadata filtering: [`spring-ai-vector-store-guide/readme.md`](../spring-ai-vector-store-guide/readme.md)

---

## 1. What `pgvector` Adds to PostgreSQL

The **`pgvector`** extension turns a regular PostgreSQL database into a persistent vector store alongside your relational data:

1. **`vector(n)` column type** — stores a fixed-length array of `n` floats (`vector(768)` for `nomic-embed-text`).
2. **Distance operators** — `<=>` (cosine distance, default for text), `<->` (Euclidean / L2 distance), and `<#>` (negative inner product).
   - Cosine distance is `0` for identical vectors; Spring AI converts distance back to a similarity **score** (`1 - distance`), so higher scores mean closer matches.
3. **Vector indexes** — **HNSW** (recommended default: high recall, works on an empty table) and **IVFFlat** (faster build, needs training rows first).

Spring AI's `PgVectorStore` implements `VectorStore` on top of `JdbcTemplate`:
- `add()` executes `INSERT ... ON CONFLICT (id) DO UPDATE`.
- `delete("topic == '...'")` compiles filter expressions to PostgreSQL JSONPath queries on `metadata::jsonb`.
- `similaritySearch()` queries `public.vector_store` ordered by `embedding <=> ?`.

---

## 2. Local Setup: PostgreSQL 18 + `pgvector` (macOS Homebrew) & TablePro

Instead of Docker, this project runs PostgreSQL 18 + `pgvector` natively on macOS via Homebrew and inspects stored rows/schemas with **TablePro**. *(A Docker option is also included below for portability.)*

> **Important Homebrew note:** The Homebrew `pgvector` bottle (`0.8.7`) is pre-built specifically for **`postgresql@18`** and **`postgresql@19`**. Installing `postgresql@18` ensures `brew install pgvector` works out of the box without compiling from source.

### 2.1 Install PostgreSQL 18 and `pgvector`

```bash
brew update
brew install postgresql@18 pgvector
```

Add `postgresql@18` binaries (`psql`, `pg_config`, etc.) to `~/.zshrc`:

```bash
echo 'export PATH="/opt/homebrew/opt/postgresql@18/bin:$PATH"' >> ~/.zshrc
source ~/.zshrc
psql --version
```
*(On Intel Macs, replace `/opt/homebrew` with `/usr/local`.)*

### 2.2 Start PostgreSQL and Create the Database

```bash
brew services start postgresql@18
brew services list
```

Connect via `psql postgres` and create the `orderdesk` role, `orderdesk` database, and enable the `vector` extension:

```sql
CREATE ROLE orderdesk WITH LOGIN SUPERUSER PASSWORD 'orderdesk';
CREATE DATABASE orderdesk OWNER orderdesk;
\c orderdesk
CREATE EXTENSION IF NOT EXISTS vector;
\dx
```

> **Note:** `CREATE EXTENSION IF NOT EXISTS vector;` requires superuser privileges (or must be created ahead of time by a superuser before Spring AI connects).

### 2.3 Quick Sanity Check in `psql`

```sql
CREATE TEMP TABLE items (id bigserial PRIMARY KEY, embedding vector(3));
INSERT INTO items (embedding) VALUES ('[1,2,3]'), ('[4,5,6]');
SELECT id, embedding, embedding <=> '[1,2,3]' AS cosine_distance
FROM items
ORDER BY cosine_distance;
```

### 2.4 Alternative: Docker Setup

```bash
docker run -d --name pgvector -p 5432:5432 \
  -e POSTGRES_USER=orderdesk \
  -e POSTGRES_PASSWORD=orderdesk \
  -e POSTGRES_DB=orderdesk \
  pgvector/pgvector:pg17
```

---

## 3. Maven & Configuration Changes in `OrderDesk`

### 3.1 Dependencies ([`pom.xml`](pom.xml#L47-L56))

Add the Spring AI PgVector starter and PostgreSQL JDBC driver (versions managed by `spring-ai-bom` `2.1.0` and Spring Boot):

```xml
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-starter-vector-store-pgvector</artifactId>
</dependency>
<dependency>
    <groupId>org.postgresql</groupId>
    <artifactId>postgresql</artifactId>
    <scope>runtime</scope>
</dependency>
```

### 3.2 Configuration ([`application.yaml`](src/main/resources/application.yaml))

Configure PostgreSQL `datasource`, switch `spring.ai.vectorstore.type` to `pgvector`, and enable `JdbcTemplate` debug logging to inspect the generated SQL:

```yaml
spring:
  application:
    name: orderdesk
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

logging:
  level:
    org:
      springframework:
        jdbc:
          core:
            JdbcTemplate: DEBUG
        ai:
          chat:
            client:
              advisor: DEBUG
```

Key properties:
- `spring.ai.vectorstore.type: pgvector` — enables `PgVectorStore` auto-configuration and disables [`SimpleVectorStoreConfig`](src/main/java/com/maahi/com/orderdesk/ai/vectorstore/SimpleVectorStoreConfig.java).
- `initialize-schema: true` — creates `CREATE EXTENSION IF NOT EXISTS vector`, the `public.vector_store` table, and `spring_ai_vector_index` on startup (disabled by default).
- `dimensions: 768` — must match `nomic-embed-text` (`768` floats).

---

## 4. Code Portability Refactor (`VectorStore` Interface)

To make ingestion and search work identically across `SimpleVectorStore` and `PgVectorStore`, the hardcoded `@Qualifier("simpleVStore")` injection was replaced with the portable `VectorStore` interface:

1. **[`SimpleVectorStoreConfig`](src/main/java/com/maahi/com/orderdesk/ai/vectorstore/SimpleVectorStoreConfig.java#L17-L24):** Exposes the bean as `VectorStore` (still gated by `@ConditionalOnProperty(name = "spring.ai.vectorstore.type", havingValue = "simple")`).
2. **[`PolicyIngestionService`](src/main/java/com/maahi/com/orderdesk/ai/etl/service/PolicyIngestionService.java#L29-L59):** Injects `VectorStore` and only writes `./data/simple_vectore_store.json` when `vectorStore instanceof SimpleVectorStore simple`.
3. **[`PolicySearchController`](src/main/java/com/maahi/com/orderdesk/controller/PolicySearchController.java#L23-L25):** Injects `VectorStore` directly with no qualifier, so all `/api/v1/policy/search` filters and queries work unchanged against PostgreSQL.

---

## 5. Testing, SQL Inspection & TablePro

Start Ollama, run `./mvnw spring-boot:run`, and test via Swagger UI (`http://localhost:8080/swagger-ui/index.html`) or `curl`:

### 5.1 Ingest & Search Policies

```bash
# 1. Load all 4 policy files (16 sections / chunks) into public.vector_store
curl -X POST http://localhost:8080/api/v1/ingest/policy

# 2. Semantic search without exact keywords
curl -G "http://localhost:8080/api/v1/policy/search" \
  --data-urlencode "q=How many days do I have to send back a jacket?" \
  --data-urlencode "top=3"

# 3. Metadata filter search (compiled to PostgreSQL JSONPath)
curl -G "http://localhost:8080/api/v1/policy/search" \
  --data-urlencode "q=How long does it take?" \
  --data-urlencode "topic=warranty"
```

### 5.2 Generated SQL (`JdbcTemplate` DEBUG logs)

- **Delete before re-ingest (`PolicyIngestionService`):**
  ```sql
  DELETE FROM public.vector_store WHERE metadata::jsonb @@ '$."topic" == "returns"'::jsonpath
  ```
- **Similarity search with metadata filter (`PolicySearchController`):**
  ```sql
  SELECT *, embedding <=> ? AS distance
  FROM public.vector_store
  WHERE embedding <=> ? < ?
    AND metadata::jsonb @@ '$."topic" == "warranty"'::jsonpath
  ORDER BY distance
  LIMIT ?
  ```
  - Parameter 3 is `1 - similarityThreshold` (maximum allowed cosine distance).

### 5.3 Inspecting `vector_store` in `psql` & TablePro

In **TablePro** (connected to `localhost:5432`, DB `orderdesk`, user `orderdesk`) or via `psql`:

```bash
PGPASSWORD=orderdesk psql -h localhost -U orderdesk -d orderdesk -c '\d vector_store'
```

Schema created by Spring AI:
- `id` (`uuid` primary key, `uuid_generate_v4()`)
- `content` (`text`)
- `metadata` (`json`)
- `embedding` (`vector(768)`)
- Index: `"spring_ai_vector_index" hnsw (embedding vector_cosine_ops)`

Quick query in TablePro / `psql`:
```sql
SELECT id, left(content, 50) AS content, metadata->>'topic' AS topic
FROM public.vector_store
LIMIT 10;
```

---

## 6. Common Traps & Best Practices

1. **PostgreSQL Not Running at Startup:** Because `initialize-schema: true` runs on boot, a stopped Postgres service fails startup with `PSQLException: Connection to localhost:5432 refused`. Start it with `brew services start postgresql@18`.
2. **Dimension Mismatch (`expected 1024 dimensions, not 768`):** `spring.ai.vectorstore.pgvector.dimensions` and the database column `vector(n)` must match the embedding model (`768` for `nomic-embed-text`). Changing models requires recreating/migrating the table and re-ingesting documents.
3. **2000-Dimension Limit on HNSW/IVFFlat Indexes:** Models returning >2000 dimensions (e.g., `text-embedding-3-large` at `3072`) fail index creation (`column cannot have more than 2000 dimensions for hnsw index`). Use a model ≤2000 dimensions, request truncated dimensions if supported, or set `index-type: NONE`.
4. **Homebrew `pgvector` Bottle Version:** `brew install pgvector` ships pre-built for `postgresql@18` / `postgresql@19`; older versions like `postgresql@16`/`17` cause `ERROR: extension "vector" is not available` unless compiled from source against that version's `pg_config`.
5. **Shared `DataSource`:** `PgVectorStore` uses Spring Boot's primary `DataSource`, so any other JPA/JDBC tables also point at `orderdesk` unless you configure a separate `DataSource`/`JdbcTemplate`.

---

## 7. References

- [HowToDoInJava: Spring AI PgVector Store Example: PostgreSQL Vector Search](https://howtodoinjava.com/spring-ai/spring-ai-pgvectorstore-example/)
- [Spring AI Reference: PGvector](https://docs.spring.io/spring-ai/reference/api/vectordbs/pgvector.html)
- [pgvector on GitHub](https://github.com/pgvector/pgvector)
- [pgvector Docker Images](https://hub.docker.com/r/pgvector/pgvector)
