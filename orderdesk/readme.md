# Connect Spring AI to Existing REST APIs and Services (Reference Notes)

> **Status:** Reference guide only (no new code added to `orderdesk/`). Intended for reuse when building a production backend with Spring Security.

- **Tutorial Reference:** [HowToDoInJava — Connect Spring AI to Existing REST APIs and Services](https://howtodoinjava.com/spring-ai/spring-ai-existing-rest-apis/)
- **Official Spring AI Docs:** [Tool Calling API](https://docs.spring.io/spring-ai/reference/api/tools.html) · [Spring Security Method Authorization](https://docs.spring.io/spring-security/reference/servlet/authorization/method-security.html)
- **Prerequisite Session:** [`spring-ai-tool-calling-guide/readme.md`](../spring-ai-tool-calling-guide/readme.md)

---

## 1. Core Pattern: Wrap `RestClient` / Feign in `@Tool`

Connecting Spring AI to an existing REST service uses the exact same `@Tool` + `@ToolParam` pattern from [`OrderDetailsTools`](../spring-ai-tool-calling-guide/src/main/java/com/maahi/com/orderdesk/ai/tool/OrderDetailsTools.java), except the Java tool method calls an HTTP client (`RestClient` or OpenFeign) and enforces caller identity via `ToolContext`.

```text
Authenticated User (Principal)
   │
   ▼
ChatClient.prompt()
   .user(question)
   .tools(orderApiTools)
   .toolContext(Map.of("customerId", principal.getName()))  ──► Hidden from LLM schema!
   │
   ▼
Model requests: lookupOrder({ "orderId": "ORD-1042" })
   │
   ▼
@Tool method reads orderId (@ToolParam) + customerId (ToolContext)
   └─► RestClient GET /customers/{customerId}/orders/{orderId}
   └─► Returns Lookup("FOUND" | "NOT_FOUND" | "UNAVAILABLE" | "INVALID_ORDER_ID", order)
```

---

## 2. Production Checklist for REST API Tools

### 2.1 Configure `RestClient` with Short Timeouts

Always bound connect/read timeouts so a slow downstream REST service does not stall the LLM request thread:

```java
public static RestClient orderApi(String baseUrl) {
    var http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(1))
            .build();
    var factory = new JdkClientHttpRequestFactory(http);
    factory.setReadTimeout(Duration.ofSeconds(2));
    return RestClient.builder()
            .baseUrl(baseUrl)
            .requestFactory(factory)
            .build();
}
```

### 2.2 Pass Trusted Identity with `ToolContext` (Never `@ToolParam`)

- **Pass from server code:** `.toolContext(Map.of("customerId", principal.getName()))`
- **Read inside `@Tool`:**
  ```java
  @Tool(description = "Read the current status of one order owned by the signed-in customer")
  public Lookup lookupOrder(
          @ToolParam(description = "Order ID such as ORD-1042") String orderId,
          ToolContext context) {
      Object identity = context.getContext().get("customerId");
      if (!(identity instanceof String customerId) || customerId.isBlank()) {
          throw new IllegalStateException("Authenticated customer context is required");
      }
      ...
  }
  ```
- **Why:** Spring AI excludes `ToolContext` from the generated JSON Schema, so the LLM can supply `orderId` but **cannot** choose or spoof another user's `customerId`.

### 2.3 Normalize HTTP Failures into Domain Outcomes

Never leak raw SQL, stack traces, or downstream tokens/headers into tool return values (since the LLM sees them and may echo them to the user):

- `404 Not Found` (`HttpClientErrorException.NotFound`) → `new Lookup("NOT_FOUND", null)`
- Network / timeout (`ResourceAccessException`) or `5xx`/`4xx` (`RestClientResponseException`) → `new Lookup("UNAVAILABLE", null)`
- Malformed ID → `new Lookup("INVALID_ORDER_ID", null)`

Instruct the model in the system prompt how to interpret each outcome (`FOUND`, `NOT_FOUND`, `UNAVAILABLE`, `INVALID_ORDER_ID`) and never guess on `UNAVAILABLE`.

### 2.4 Backend Security & Authorization (Spring Security)

- **`ToolContext` does not authenticate outbound HTTP calls:** Attach service-to-service credentials / user JWT forwarding on `RestClient` (outside tool arguments).
- **Re-check ownership in the backend REST service:** Verify `principal.getName()` matches both the path `customerId` and the stored order's owner. Return `404 NOT_FOUND` on mismatch so the API never confirms whether another user's order ID exists.
- **Mutations require out-of-band confirmation + idempotency keys:** Never expose the final confirmation endpoint as a `@Tool` that the model can invoke on its own.

### 2.5 Adapter & Schema Testing (Without Calling an LLM)

1. **`MockRestServiceServer.bindTo(restClientBuilder)`**: Verify the exact URL path uses the trusted `customerId` from `ToolContext` and confirm `404` maps to `NOT_FOUND` (not `UNAVAILABLE`).
2. **`ToolCallbacks.from(orderApiTools)`**: Assert `getToolDefinition().inputSchema()` contains `"orderId"` and **does not** contain `"customerId"`.
3. **Authorization unit test**: Verify calling the backend service as Alice for Bob's order throws `404`.
