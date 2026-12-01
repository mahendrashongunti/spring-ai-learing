# Spring AI `ChatClient` API: Fluent Chat Guide (`OrderDesk`)

- **Tutorial Reference:** [HowToDoInJava — Spring AI ChatClient API: Fluent Chat Examples](https://howtodoinjava.com/spring-ai/spring-ai-chatclient/)
- **Prerequisites & Base Setup:** See [`getting-started-withs-spring-ai-ollama-app/readme.md`](../getting-started-withs-spring-ai-ollama-app/readme.md) for Maven dependencies (`pom.xml`), Ollama setup (`qwen2.5:3b`), `application.yaml`, `DemoTools`, Swagger UI, and the initial `/api/v1/` and `/api/v1/ask` endpoints.

---

## 1. What Is `ChatClient`?

`ChatClient` is Spring AI’s fluent API for sending prompts to a language model and reading its responses. It lets a Spring Boot application use one consistent calling pattern across plain text, structured Java objects, response metadata, and streaming.

A `ChatClient` call reads as a fluent pipeline from left to right:

1. **Start a prompt:** `prompt()`
2. **Add messages, templates, options, tools, or advisors:** `user(...)`, `system(...)`, `options(...)`, `tools(...)`, `advisors(...)`
3. **Choose an execution mode:** `call()` (blocking/synchronous) or `stream()` (reactive streaming)
4. **Select the output format:** `content()`, `entity(...)`, or `chatResponse()`

```text
Prepare Request                         Execute          Consume Result
─────────────────────────────────────   ──────────────   ──────────────────────────────────
prompt()
  .user(...) / .system(...)             .call()     ──►  .content() / .entity() / .chatResponse()
  .options(...) / .tools(...)           .stream()   ──►  .content() (Flux<String>)
```

### `ChatClient` vs `ChatModel`

- **`ChatModel`** is the lower-level abstraction: it accepts a `Prompt` and returns a `ChatResponse`, leaving each provider starter to handle the underlying HTTP protocol.
- **`ChatClient`** wraps `ChatModel` with fluent request construction, reusable client-level defaults (`defaultSystem`, `defaultOptions`, `defaultAdvisors`, `defaultTools`), and automatic output conversion.
- **Advisors** are interceptors that run around each model call—for example, attaching conversation history (`ChatMemory`) before a request or logging after a response.
- **Tools** are Java methods (annotated with `@Tool`, like [`DemoTools`](src/main/java/com/maahi/com/orderdesk/ai/tool/DemoTools.java)) that the model can ask your application to execute.

---

## 2. Configuring Multiple Clients with Shared Defaults

Spring AI auto-configures a `ChatClient.Builder` bean rather than a single pre-built `ChatClient`. This design lets you build multiple purpose-specific clients that share the same Ollama connection while keeping their instructions and options isolated.

In [`ChatClientConfig`](src/main/java/com/maahi/com/orderdesk/ai/chat/ChatClientConfig.java), we configure two beans—`supportClient` for answering customer questions and `summaryClient` for producing short one-line summaries:

```java
package com.maahi.com.orderdesk.ai.chat;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ChatClientConfig {
  static final String SUPPORT_RULES =
      """
      You are OrderDesk, the support assistant of an online store.
      Answer in at most three sentences.
      Delivery: Pune, Mumbai and Delhi in 2 days; every other city in India in 5 days.
      Delivery is free above INR 499; below that it costs INR 49.
      We do not deliver outside India.
      let the user know when is ask for discount : provide complete details ....
      when the shipping is not free let them know that above INR 499 is free
      """;

  @Bean
  ChatClient supportClient(ChatClient.Builder builder) {
    return builder.defaultSystem(SUPPORT_RULES).build();
  }

  @Bean
  ChatClient summaryClient(ChatClient.Builder builder) {
    return builder
        .defaultSystem("Summarize the customer's message in one line of at most 15 words.")
        .build();
  }
}
```

### How Client Defaults Work

- **Isolated builders:** Spring injects a fresh, empty `ChatClient.Builder` into each `@Bean` method, so `summaryClient` does not inherit `supportClient`'s `SUPPORT_RULES`.
- **Bean naming:** Each method name (`supportClient`, `summaryClient`) becomes the Spring bean name used for injection.
- **System prompts once:** `.defaultSystem(...)` attaches the instructions to every request sent through that client, so controllers never have to repeat them.
- **Additional builder defaults:** You can also configure `.defaultOptions(...)`, `.defaultAdvisors(...)`, or `.defaultTools(...)`. For example, to set a client-wide temperature:
  ```java
  builder.defaultOptions(OllamaChatOptions.builder().temperature(0.5))
  ```
  > **Spring AI 2.x note:** Pass the options **builder** directly to `defaultOptions(...)` without calling `.build()`—Spring AI builds it for you. (Spring AI 1.x passed a built `ChatOptions` instance instead.)
- **Per-request overrides:** Any single request can still override client defaults (for instance, calling `.system(...)` or `.options(...)` in the fluent chain).

---

## 3. Injecting Multiple `ChatClient` Beans in `ChatController`

When an application defines only one `ChatClient` bean, Spring injects it automatically by type. Once `summaryClient` is added alongside `supportClient`, Spring needs `@Qualifier` to know which bean belongs to each constructor parameter:

```java
@RestController
@RequestMapping(path = "/api/v1")
public class ChatController {

  private final ChatClient supportClient;
  private final ChatClient summaryClient;

  public ChatController(
      @Qualifier("supportClient") ChatClient supportClient,
      @Qualifier("summaryClient") ChatClient summaryClient) {
    this.supportClient = supportClient;
    this.summaryClient = summaryClient;
  }
  // ...
}
```

Using `private final` fields with constructor injection guarantees both clients are initialized at startup and keeps [`ChatController`](src/main/java/com/maahi/com/orderdesk/controller/ChatController.java) easy to test outside Spring.

---

## 4. Fluent `ChatClient` Patterns in Practice

All endpoints below live in [`ChatController`](src/main/java/com/maahi/com/orderdesk/controller/ChatController.java) under `/api/v1` and build progressively on `supportClient` and `summaryClient`. You can test each one directly in **Swagger UI** at [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html) using **Try it out** with the sample inputs below.

### 4.1 Filling Template Parameters (`/api/v1/greet`)

Rather than concatenating user inputs into strings manually, you can pass a lambda to `.user(...)` using `.text(...)` with `{placeholder}` variables and `.param(...)` bindings. Spring AI substitutes every placeholder before sending the prompt to the model.

```java
@GetMapping("/greet")
public ResponseEntity<String> greet(@RequestParam("customer") String customer) {
  String response =
      supportClient
          .prompt()
          .user(
              u -> u.text("Greet {name} and ask how can help u today . ").param("name", customer))
          .call()
          .content();
  return ResponseEntity.ok().body(response);
}
```

**Swagger UI Input (`GET /api/v1/greet`):**
- `customer`: `Priya`

**Sample Response:**

```text
Hello Priya! How can I assist you today?
```

The key passed to `.param("name", ...)` must match `{name}` in `.text(...)` without the braces. For more advanced prompt templates, see [Spring AI PromptTemplate](https://howtodoinjava.com/spring-ai/prompt-template-example/).

---

### 4.2 Returning a Java Record with `entity()` (`/api/v1/quote`)

When your application needs structured fields instead of free-form prose, replace `.content()` with `.entity(ShippingQuote.class)`. Spring AI automatically appends JSON schema instructions to the prompt and deserializes the model's JSON response into a Java `record`.

First, [`ShippingQuote`](src/main/java/com/maahi/com/orderdesk/model/ShippingQuote.java) defines the response shape:

```java
package com.maahi.com.orderdesk.model;

public record ShippingQuote(String city, boolean isDeliverable, int days, int shippingCost) {}
```

The `/api/v1/quote` endpoint fills two template parameters (`orderValue` and `city`) and maps the response to `ShippingQuote`:

```java
@GetMapping("/quote")
public ResponseEntity<ShippingQuote> quote(
    @RequestParam("city") String city, @RequestParam("order-value") BigDecimal orderValue) {
  ShippingQuote quote =
      supportClient
          .prompt()
          .user(u ->
              u.text(
                      "Give the delivery quote for an order of INR{orderValue} to location {city} . ")
                  .param("orderValue", orderValue)
                  .param("city", city))
          .call()
          .entity(ShippingQuote.class);
  return ResponseEntity.ok().body(quote);
}
```

**Swagger UI Inputs (`GET /api/v1/quote`):**
- `city`: `Indore`
- `order-value`: `350`

**Sample Response:**

```json
{"city":"Indore","isDeliverable":true,"days":5,"shippingCost":49}
```

> **Important:** `.entity()` validates the **structure** of the returned JSON, not the correctness of the business logic. Language models can still miscalculate numbers or return malformed JSON even at low temperatures. Always compute authoritative prices or eligibility in Java code (e.g., via services or `@Tool` methods) and handle conversion/validation errors before trusting structured output. See [Structured Output Converters](https://howtodoinjava.com/spring-ai/structured-output-converters/).

---

### 4.3 Reading Token Usage from `ChatResponse` (`/api/v1/ask-with-usage`)

Calling `.content()` discards response metadata. When you need token counts, finish reasons, or model metadata, terminate the chain with `.chatResponse()` instead.

A **token** is a small chunk of text (often part of a word). Hosted LLM providers bill by prompt and completion tokens, so tracking `Usage` helps you monitor prompt size and cost:

```java
@GetMapping("/ask-with-usage")
public Map<String, @Nullable String> askWithUsage(@RequestParam("q") String question) {
  ChatResponse chatResponse = supportClient.prompt().user(question).call().chatResponse();
  Usage usage = Objects.requireNonNull(chatResponse).getMetadata().getUsage();
  return Map.of(
      "answer",
      Objects.requireNonNull(
          Objects.requireNonNull(chatResponse.getResult()).getOutput().getText()),
      "promptTokens",
      usage.getPromptTokens().toString(),
      "completionTokens",
      usage.getCompletionTokens().toString());
}
```

**Swagger UI Input (`GET /api/v1/ask-with-usage`):**
- `q`: `Do you deliver to London?`

**Sample Response:**

```json
{
  "promptTokens": "89",
  "completionTokens": "20",
  "answer": "No, we do not deliver to London. Our delivery services are currently only available within India."
}
```

Notice that even a short 5-word question uses ~89 `promptTokens` because `SUPPORT_RULES` (`defaultSystem`) is sent with every request. Also keep in mind that `Map.of(...)` does not preserve key order and throws a `NullPointerException` if any value is `null` (so verify provider usage support before calling `.toString()`).

---

### 4.4 Overriding Model Options for One Request (`/api/v1/ask-creative`)

To adjust model behavior for a single endpoint without changing `application.yaml` or your `ChatClient` bean, pass `.options(...)` in the request chain. Here `/api/v1/ask-creative` raises the temperature from `0.2` to `0.9`:

```java
@GetMapping("/ask-creative")
public ResponseEntity<String> askCreative(@RequestParam("q") String question) {
  String response =
      supportClient
          .prompt()
          .user(question)
          .options(OllamaChatOptions.builder().temperature(0.9))
          .call()
          .content();
  return ResponseEntity.ok().body(response);
}
```

**Swagger UI Input (`GET /api/v1/ask-creative`):**
- `q`: `Do you deliver to Pune?`

**Sample Response:**

```text
Yes, we deliver to Pune within 2 days of placing your order.
```

- As with `defaultOptions(...)`, pass `OllamaChatOptions.builder()` directly without calling `.build()`.
- Unspecified settings—such as the `qwen2.5:3b` model name—fall back to `application.yaml`.
- Because `OllamaChatOptions` is Ollama-specific, switching to another model provider later would require swapping that options class. Also remember that a higher temperature increases randomness in rule interpretation, not just phrasing.

---

### 4.5 Using a Second `ChatClient` for Summaries (`/api/v1/summary`)

Instead of overriding the system prompt on `supportClient`, `/api/v1/summary` uses the dedicated `summaryClient` bean configured with its own 15-word summarization prompt:

```java
@GetMapping("/summary")
public ResponseEntity<String> summary(@RequestParam("message") String message) {
  String response = summaryClient.prompt().user(message).call().content();
  return ResponseEntity.ok().body(response);
}
```

**Swagger UI Input (`GET /api/v1/summary`):**
- `message`: `Hi, I ordered a blue kettle last week, order ORD-1042, it still has not arrived and the tracking page shows nothing. Can you check?`

**Sample Response:**

```text
Order status: Blue kettle, ORD-1042, not delivered, tracking shows nothing.
```

You can extend this same multi-client pattern to route different tasks to completely different models by giving each `ChatClient` bean its own `defaultOptions(...)` with a different model name (for example, pairing a text model with a vision model).

---

## 5. Streaming the Response with Server-Sent Events (`/api/v1/stream`)

Interactive chat UIs usually display tokens as the model generates them rather than waiting for the entire reply. Replace `.call()` with `.stream()` so `.content()` returns a reactive `Flux<String>` (from Project Reactor) instead of a blocking `String`:

```java
@GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
public ResponseEntity<Flux<String>> stream(@RequestParam("q") String question) {
  Flux<String> response = supportClient.prompt().user(question).stream().content();
  return ResponseEntity.ok().body(response);
}
```

Setting `produces = MediaType.TEXT_EVENT_STREAM_VALUE` (`text/event-stream`) instructs Spring MVC to flush each chunk as a Server-Sent Event (`data:...` line) as soon as it arrives—compatible with browser `EventSource` clients.

**Swagger UI Input (`GET /api/v1/stream`):**
- `q`: `Explain your delivery charges in two sentences.`

**Test Live Streaming Directly in Browser:**
- Open this link in your browser to watch tokens stream in real time:
  [http://localhost:8080/api/v1/stream?q=Explain%20your%20delivery%20charges%20in%20two%20sentences.](http://localhost:8080/api/v1/stream?q=Explain%20your%20delivery%20charges%20in%20two%20sentences.)

**Sample SSE Output:**

```text
data:Our

data: delivery

data: charges

data: are
...
```

> **Note:** Swagger UI waits until the stream finishes before showing the full response body, so opening the link directly in a browser tab (or consuming it via `EventSource`) lets you see each `data:` chunk arrive live. For browser integration details and error-handling caveats, see [Spring AI Streaming Responses with Server-Sent Events](https://howtodoinjava.com/spring-ai/spring-ai-streaming-sse/).

---

## 6. FAQs

### 6.1 When should I use `ChatModel` instead of `ChatClient`?
Use `ChatModel` when you need lower-level control to construct `Prompt` objects and inspect `ChatResponse` directly. `ChatClient` builds on top of `ChatModel` with a fluent API, defaults, advisors, and structured output conversion.

### 6.2 Can I create a `ChatClient` without the auto-configured builder?
Yes: `ChatClient.create(chatModel)` and `ChatClient.builder(chatModel)` build a client around an existing `ChatModel`. However, a manually constructed builder does not automatically inherit Spring Boot's auto-configured customizations (such as observation and metrics conventions).

### 6.3 How do I return a `List<ShippingQuote>` instead of a single record?
Pass a `ParameterizedTypeReference` (from `org.springframework.core`) to `.entity(...)` so Spring AI asks the model for a JSON array and converts each element:

```java
List<ShippingQuote> quotes = supportClient.prompt()
    .user("...")
    .call()
    .entity(new ParameterizedTypeReference<List<ShippingQuote>>() {});
```

### 6.4 Does `supportClient` remember earlier messages?
No. Each request is stateless by default, so the model has no memory of prior calls. To retain conversation history across requests, attach a chat memory advisor (see [Spring AI Chat Memory](https://howtodoinjava.com/spring-ai/spring-ai-chat-memory/)).

### 6.5 Why does `ChatController` use `@Qualifier`?
Because [`ChatClientConfig`](src/main/java/com/maahi/com/orderdesk/ai/chat/ChatClientConfig.java) registers two beans of type `ChatClient` (`supportClient` and `summaryClient`), Spring needs `@Qualifier` on each constructor parameter to know which bean to inject.

### 6.6 How do I add tools, advisors, or images to a request?
- **Tools:** `.tools(...)` (as used in `/api/v1/ask` with [`DemoTools`](src/main/java/com/maahi/com/orderdesk/ai/tool/DemoTools.java)) — [Function Calling Example](https://howtodoinjava.com/spring-ai/spring-ai-function-calling-example/)
- **Advisors:** `.advisors(...)` — [Custom CallAdvisor & StreamAdvisor](https://howtodoinjava.com/spring-ai/spring-ai-calladvisor-streamadvisor-example/)
- **Images (Multimodal):** `.user(u -> u.text(...).media(...))` — [Spring AI Multimodality](https://howtodoinjava.com/spring-ai/spring-ai-multimodality/)

---

## 7. Key Takeaways & References

- **Keep system prompts concise:** `defaultSystem` is sent on every request and counts toward `promptTokens`.
- **Separate clients by role:** Define a dedicated `ChatClient` bean per instruction set or model configuration (`supportClient`, `summaryClient`).
- **Choose the right terminal operation:** `.content()` for text, `.entity(...)` for structured Java records, `.chatResponse()` for token usage/metadata, and `.stream().content()` for SSE streaming.
- **Verify critical logic in Java:** Treat LLM structured output as parsed text—compute authoritative prices and business rules in Java code.

### References
- [Spring AI Reference: Chat Client API](https://docs.spring.io/spring-ai/reference/api/chatclient.html)
- [Spring AI Reference: Ollama Chat](https://docs.spring.io/spring-ai/reference/api/chat/ollama-chat.html)
- [HowToDoInJava: Spring AI Tutorial Series](https://howtodoinjava.com/series/spring-ai-tutorial/)
- [Source Code on GitHub (`orderdesk`)](https://github.com/lokeshgupta1981/spring-ai-examples/tree/master/orderdesk)
