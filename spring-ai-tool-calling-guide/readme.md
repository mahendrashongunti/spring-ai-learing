# Spring AI Tool Calling: Let the Model Call Java Methods (`@Tool`) (`OrderDesk`)

- **Tutorial Reference:** [HowToDoInJava — Spring AI Tool Calling: Let the Model Call Java Methods](https://howtodoinjava.com/spring-ai/spring-ai-function-calling-example/)
- **Official Spring AI Docs:** [Tool Calling API](https://docs.spring.io/spring-ai/reference/api/tools.html) · [Ollama Tool-Capable Models](https://ollama.com/search?c=tools)
- **Prerequisites & Earlier Sessions:**
  - Base setup (Maven, Ollama `qwen2.5:3b`, `application.yaml`, Swagger UI): [`getting-started-withs-spring-ai-ollama-app/readme.md`](../getting-started-withs-spring-ai-ollama-app/readme.md)
  - `ChatClient` fluent API (`supportClient`, `summaryClient`): [`spring-ai-chat-api-fluent-guide/readme.md`](../spring-ai-chat-api-fluent-guide/readme.md)
  - System prompts & templates: [`spring-ai-prompts-guide/readme.md`](../spring-ai-prompts-guide/readme.md)
  - Structured output (`record` responses): [`spring-ai-structured-output-guide/readme.md`](../spring-ai-structured-output-guide/readme.md)
  - `PgVectorStore` & PostgreSQL `orderdesk` DB setup: [`spring-ai-pgvectorstore-guide/readme.md`](../spring-ai-pgvectorstore-guide/readme.md)
  - RAG Advisors (`QuestionAnswerAdvisor` & `RetrievalAugmentationAdvisor`): [`spring-ai-rag-advisors-guide/readme.md`](../spring-ai-rag-advisors-guide/readme.md)
  - Building a Knowledge Assistant (`knowledge-base-starter`, tests pending): [`spring-ai-knowledge-assistant-guide/readme.md`](../spring-ai-knowledge-assistant-guide/readme.md)

---

## 1. How Tool Calling Works in Spring AI

A language model only knows its training data and what is placed in the prompt—it cannot query live orders such as *"What is the status of order ORD-1039?"*. **Tool calling** bridges that gap while keeping Java code and database access strictly inside your application:

```text
Customer Question ("What is the status of order ORD-1039?")
   │
   ▼
1. ToolChatController ─► supportClient.prompt().user(question).tools(orderDetailsTools).call()
   │
   ▼
2. Spring AI sends question + JSON schemas of @Tool methods to Ollama (qwen2.5:3b)
   │
   ▼
3. Model replies with tool call request: getOrderDetails({ "orderId": "ORD-1039" })
   │
   ▼
4. DefaultToolCallingManager / MethodToolCallback invokes OrderDetailsTools.getOrderDetails("ORD-1039")
   │   └─► OrderDetailsService ─► OrderDetailsRepository (PostgreSQL orders table)
   │   └─► Converts Optional<OrderInfo> result to JSON
   ▼
5. Spring AI sends tool JSON back to Ollama ─► Model writes the final customer response
```

- **The model never runs your Java code** — it only proposes a tool name and JSON arguments; Spring AI executes the Java method with your Spring beans, security checks, and DB access.
- **Model requirement:** Use a tool-capable Ollama model such as `qwen2.5:3b` (configured in [`application.yaml`](src/main/resources/application.yaml#L11-L14)).

---

## 2. Dependencies, Lombok & PostgreSQL Setup

### 2.1 Maven Dependencies & Plugins ([`pom.xml`](pom.xml))

This session adds **Spring Data JPA** (for `@Entity` / `JpaRepository` order lookups against PostgreSQL) and **Lombok** (with Java 25 annotation-processor configuration):

```xml
<!-- Normal CRUD operations with @Entity and JpaRepository -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>

<!-- Lombok (optional + excluded from repackaged boot jar) -->
<dependency>
    <groupId>org.projectlombok</groupId>
    <artifactId>lombok</artifactId>
    <optional>true</optional>
</dependency>
```

And in `<build><plugins>` ([`pom.xml`](pom.xml#L100-L125)):

```xml
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-compiler-plugin</artifactId>
    <configuration>
        <annotationProcessorPaths>
            <path>
                <groupId>org.projectlombok</groupId>
                <artifactId>lombok</artifactId>
            </path>
        </annotationProcessorPaths>
    </configuration>
</plugin>
<plugin>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-maven-plugin</artifactId>
    <configuration>
        <excludes>
            <exclude>
                <groupId>org.projectlombok</groupId>
                <artifactId>lombok</artifactId>
            </exclude>
        </excludes>
    </configuration>
</plugin>
```

### 2.2 PostgreSQL Configuration ([`application.yaml`](src/main/resources/application.yaml#L25-L33))

JPA shares the existing `orderdesk` PostgreSQL datasource alongside `PgVectorStore`:

```yaml
  datasource:
    url: jdbc:postgresql://localhost:5432/orderdesk
    username: orderdesk
    password: orderdesk
  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false
```

- Using `ddl-auto: validate` verifies the `orders` schema at startup without letting Hibernate alter Spring AI's `vector_store` table.
- Setting `open-in-view: false` keeps DB sessions confined to transactional/service boundaries.

### 2.3 PostgreSQL `orders` Schema & Sample Data

Run the DDL and seed data against the `orderdesk` PostgreSQL database (as documented in [`OrderDetailsEntity`](src/main/java/com/maahi/com/orderdesk/entiy/OrderDetailsEntity.java#L17-L28)):

```sql
DROP TABLE IF EXISTS orders;
CREATE TABLE orders (
    order_id      VARCHAR(10) PRIMARY KEY,
    customer_name VARCHAR(50) NOT NULL,
    city          VARCHAR(30) NOT NULL,
    status        VARCHAR(20) NOT NULL,
    total_inr     DECIMAL(10, 2) NOT NULL,
    placed_on     DATE NOT NULL,
    delivered_on  DATE
);

INSERT INTO orders VALUES
  ('ORD-1031', 'Priya Sharma', 'Pune',      'DELIVERED',  1299.00, DATE '2026-10-01', DATE '2026-10-03'),
  ('ORD-1032', 'Rahul Verma',  'Mumbai',    'DELIVERED',   349.00, DATE '2026-10-02', DATE '2026-10-04'),
  ('ORD-1033', 'Anita Desai',  'Jaipur',    'DELIVERED',  2499.00, DATE '2026-10-02', DATE '2026-10-07'),
  ('ORD-1034', 'Vikram Singh', 'Delhi',     'RETURNED',    899.00, DATE '2026-10-03', DATE '2026-10-05'),
  ('ORD-1035', 'Meera Iyer',   'Chennai',   'DELIVERED',  4599.00, DATE '2026-10-04', DATE '2026-10-09'),
  ('ORD-1036', 'Priya Sharma', 'Pune',      'DELIVERED',   199.00, DATE '2026-10-05', DATE '2026-10-07'),
  ('ORD-1037', 'Arjun Nair',   'Kochi',     'CANCELLED',  1599.00, DATE '2026-10-06', NULL),
  ('ORD-1038', 'Sneha Patil',  'Pune',      'DELIVERED',   749.00, DATE '2026-10-07', DATE '2026-10-09'),
  ('ORD-1039', 'Rahul Verma',  'Mumbai',    'SHIPPED',    3299.00, DATE '2026-10-12', NULL),
  ('ORD-1040', 'Karan Mehta',  'Ahmedabad', 'SHIPPED',     559.00, DATE '2026-10-13', NULL),
  ('ORD-1041', 'Fatima Khan',  'Delhi',     'PLACED',      999.00, DATE '2026-10-15', NULL),
  ('ORD-1042', 'Meera Iyer',   'Chennai',   'PLACED',    12999.00, DATE '2026-10-16', NULL);
```

---

## 3. Domain, Tool Definitions & Endpoint Implementation

### 3.1 JPA Entity, Repository & Service

- **[`OrderDetailsEntity`](src/main/java/com/maahi/com/orderdesk/entiy/OrderDetailsEntity.java)**: Maps to the `orders` table using `@Getter`, `@Setter`, `@ToString`, `@NoArgsConstructor`, and `HibernateProxy`-safe `equals`/`hashCode` based solely on `orderId`.
- **[`OrderDetailsRepository`](src/main/java/com/maahi/com/orderdesk/repository/OrderDetailsRepository.java)**: Extends `JpaRepository<OrderDetailsEntity, String>` and adds `List<OrderDetailsEntity> findByCustomerName(String customerName)`.
- **[`OrderDetailsService`](src/main/java/com/maahi/com/orderdesk/service/OrderDetailsService.java)**: Maps `OrderDetailsEntity` rows into `OrderDetailsTools.OrderInfo` DTO records for `getOrderDetailsById(orderId)` and `getOrderDetailsByCustomerFullName(customerName)`.

### 3.2 Spring AI `@Tool` Component ([`OrderDetailsTools`](src/main/java/com/maahi/com/orderdesk/ai/tool/OrderDetailsTools.java))

Exposes three narrow order operations as `@Tool` methods with `@ToolParam` examples so `qwen2.5:3b` selects the right tool and argument format:

1. **`getOrderDetails(orderId)`** — Looks up a single order (`Optional<OrderInfo>`) by ID (`"ORD-1042"`).
2. **`listOrders(customerName)`** — Lists all orders (`List<OrderInfo>`) for a customer's full name (`"Priya Sharma"`).
3. **`requestCancellation(orderId)`** — Safe cancellation helper: checks order status and **only** returns confirmation instructions when `status == "PLACED"` rather than mutating the database directly.

> **Earlier Shipping Helper:** [`DemoTools`](src/main/java/com/maahi/com/orderdesk/ai/tool/DemoTools.java) from the Getting Started / ChatClient sessions (`isFreeShipping`) remains in `ai/tool/`.

### 3.3 Endpoint ([`ToolChatController`](src/main/java/com/maahi/com/orderdesk/controller/ToolChatController.java))

Injects the `supportClient` bean from [`ChatClientConfig`](src/main/java/com/maahi/com/orderdesk/ai/chat/ChatClientConfig.java) and attaches `.tools(orderDetailsTools)` per request on `GET /api/v1/tools/ask`:

```java
@GetMapping("/ask")
String ask(@RequestParam String question) {
    return supportClient
            .prompt()
            .user(question)
            .tools(orderDetailsTools)
            .call()
            .content();
}
```

- Attaching `.tools(orderDetailsTools)` per request (instead of `.defaultTools(...)` on every `ChatClient`) limits tool token overhead and prevents unintended tool invocation on unrelated prompts.

---

## 4. Testing with `curl` & Inspecting Tool Calls

Ensure PostgreSQL (`orderdesk` DB with the `orders` table seeded) and Ollama (`qwen2.5:3b`) are running, then start the app with `./mvnw spring-boot:run`:

```bash
# 1. Single order lookup -> calls getOrderDetails("ORD-1039")
curl -G "http://localhost:8080/api/v1/tools/ask" \
  --data-urlencode "question=What is the status of order ORD-1039?"

# 2. Customer orders lookup -> calls listOrders("Meera Iyer")
curl -G "http://localhost:8080/api/v1/tools/ask" \
  --data-urlencode "question=Which orders has Meera Iyer placed, and which of them are delivered?"

# 3. Cancellation guard on PLACED order -> asks user to confirm on order page
curl -G "http://localhost:8080/api/v1/tools/ask" \
  --data-urlencode "question=Please cancel order ORD-1041"

# 4. Cancellation blocked on DELIVERED order
curl -G "http://localhost:8080/api/v1/tools/ask" \
  --data-urlencode "question=Please cancel order ORD-1031"

# 5. Unknown order id -> graceful message without leaking stack traces
curl -G "http://localhost:8080/api/v1/tools/ask" \
  --data-urlencode "question=Where is order ORD-9999?"
```

### Inspecting Tool Schemas & Logs

- **Schema generation:** `ToolCallbacks.from(orderDetailsTools)` turns each `@Tool` method into a JSON Schema (`name`, `description`, `inputSchema`). Because `spring-boot-starter-parent` compiles with `-parameters`, parameter names like `orderId` and `customerName` are preserved automatically.
- **Execution logs:** Enable `logging.level.org.springframework.ai=DEBUG` to observe `DefaultToolCallingManager`, `MethodToolCallback`, and `DefaultToolCallResultConverter` in console logs.

---

## 5. Production Best Practices & Common Traps

1. **Tool Errors Visible to the LLM:** Unhandled runtime exceptions in a `@Tool` are sent back to the model as tool output by default (controlled by `spring.ai.tools.throw-exception-on-error`). Return safe domain messages rather than SQL or stack traces.
2. **Prevent Infinite Tool Loops:** Spring AI 2.x enforces call caps automatically:
   - `spring.ai.tools.limits.max-total-tool-calls` (default `150`)
   - `spring.ai.tools.limits.max-calls-per-tool-default` (default `40`)
   - `spring.ai.tools.limits.max-calls-per-tool.<toolName>`
   - `spring.ai.tools.limits.on-limit-exceeded=return-error-response`
3. **Authorization via `ToolContext` (Not Prompt Parameters):** Never trust a `userId` or `customerName` supplied by the model as authorization. Pass trusted identity from your authenticated session via `.toolContext(Map.of("userId", id))` and read it via a `ToolContext` method parameter (hidden from the LLM JSON schema).
4. **Confirm Side Effects:** Mutating tools (cancelling orders, refunds) should either require explicit confirmation (`requestCancellation` pattern) or enforce server-side approval rules.
5. **Direct Return (`@Tool(returnDirect = true)`):** Use when a tool already produces the exact final payload and should skip the second LLM call.
6. **Small Models & Tool Count:** Keep `@Tool` descriptions short and pass only the tools relevant to the endpoint so `qwen2.5:3b` does not waste prompt tokens or pick the wrong tool.

---

## 6. Session Notes & Q&A

### Q: Do we need `spring-boot-starter-data-jpa` for `@Entity`, `JpaRepository`, and normal CRUD operations, or is it already included in `spring-ai-starter-vector-store-pgvector`?

**Yes, you need to add `spring-boot-starter-data-jpa`.**

`spring-ai-starter-vector-store-pgvector` only brings in `spring-boot-starter-jdbc` (`JdbcTemplate` / `DataSource` / transactions) — it does **not** include Hibernate, `jakarta.persistence.@Entity`, or `JpaRepository`.

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>
```

**Notes when sharing PostgreSQL with `PgVectorStore`:**
- `PgVectorStore` (`JdbcTemplate`) and Spring Data JPA share the same `spring.datasource.*` and `org.postgresql:postgresql` driver automatically.
- Use `spring.jpa.hibernate.ddl-auto: validate` (or `none` / `update`) rather than `create-drop` so Hibernate does not drop or recreate Spring AI's `vector_store` table.
- *(Alternative without JPA: `spring-boot-starter-jdbc` is already on the classpath, so `JdbcClient` / `JdbcTemplate` works without extra dependencies if you prefer raw SQL over `@Entity` + `JpaRepository`.)*

---

### Q: Using `@Getter @Setter @ToString @NoArgsConstructor` + Hibernate-safe `equals`/`hashCode` vs `@Data` on a JPA `@Entity` — does it reduce performance?

**No — it does not reduce performance. In fact, `@Data` on a JPA `@Entity` is slower and causes Hibernate bugs.**

`@Data` is a shortcut for `@Getter` + `@Setter` + `@ToString` + `@RequiredArgsConstructor` + `@EqualsAndHashCode` (over **all** fields).

| Aspect | `@Getter @Setter @ToString @NoArgsConstructor` + `HibernateProxy` `equals`/`hashCode` | `@Data` on `@Entity` |
| --- | --- | --- |
| **CPU / Memory** | Compares only `orderId` (`equals`) and returns `getClass().hashCode()` (`hashCode`) — **faster** than comparing all 7 columns | Compares **all 7 fields** in `equals` and hashes **all 7 fields** in `hashCode` |
| **Lazy Loading / DB Queries** | `equals`/`hashCode` uses `HibernateProxy` persistent class without initializing lazy fields/proxies | Calling `equals`/`hashCode`/`toString` triggers extra `SELECT` queries on lazy fields or throws `LazyInitializationException` |
| **`HashSet` / `Map` Correctness** | `hashCode()` stays constant before & after setting `@Id` or mutating `status`/`totalInr` | Mutating any column (`status`, `city`, etc.) changes `hashCode()` and **breaks `Set`/`Map` lookups** |
| **JPA Requirement** | `@NoArgsConstructor` satisfies the JPA spec safely | Same if no `final` fields exist, but unsafe `equals`/`hashCode` |

> **Tips:**
> - If you later add `@ManyToOne(fetch = LAZY)` or `@OneToMany` relationships to [`OrderDetailsEntity`](src/main/java/com/maahi/com/orderdesk/entiy/OrderDetailsEntity.java), add `@ToString.Exclude` on those relationship fields so logging the entity never triggers extra SQL queries or `StackOverflowError`.
> - Spring Boot's default `CamelCaseToUnderscoresNamingStrategy` automatically maps `orderId` → `order_id`, `customerName` → `customer_name`, `totalInr` → `total_inr`, `placedOn` → `placed_on`, and `deliveredOn` → `delivered_on`.

---

## 7. References

- [HowToDoInJava: Spring AI Tool Calling: Let the Model Call Java Methods](https://howtodoinjava.com/spring-ai/spring-ai-function-calling-example/)
- [Spring AI Reference: Tool Calling](https://docs.spring.io/spring-ai/reference/api/tools.html)
- [Ollama Models Supporting Tools](https://ollama.com/search?c=tools)
