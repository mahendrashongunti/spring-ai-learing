# Spring AI Streaming Responses with Server-Sent Events (`OrderDesk`)

- **Tutorial Reference:** [HowToDoInJava — Spring AI Streaming Responses with Server-Sent Events](https://howtodoinjava.com/spring-ai/spring-ai-streaming-sse/)
- **Prerequisites & Earlier Sessions:**
  - Base setup (Maven, Ollama `qwen2.5:3b`, `application.yaml`, Swagger UI): [`getting-started-withs-spring-ai-ollama-app/readme.md`](../getting-started-withs-spring-ai-ollama-app/readme.md)
  - `ChatClient` fluent API (`supportClient`, `summaryClient`, `.entity()`, `.chatResponse()`): [`spring-ai-chat-api-fluent-guide/readme.md`](../spring-ai-chat-api-fluent-guide/readme.md)
  - System prompts, `.st` templates, and few-shot evaluation: [`spring-ai-prompts-guide/readme.md`](../spring-ai-prompts-guide/readme.md)
  - Structured output (`BeanOutputConverter`, records, lists, maps, native JSON): [`spring-ai-structured-output-guide/readme.md`](../spring-ai-structured-output-guide/readme.md)

---

## 1. Complete Responses vs. Streaming Responses

When an LLM generates a multi-sentence answer locally (for example, `qwen2.5:3b` on CPU), waiting for the entire reply can take 10–25 seconds:

- **Blocking (`.call().content()`):** Waits until the model generates the very last token, then returns the full `String`.
- **Streaming (`.stream().content()`):** Immediately returns a reactive `Flux<String>` that emits small chunks (tokens, word pieces, spaces, or fragments) as soon as the model generates them.

```text
Blocking (.call().content())
  Request ──────────────────────────[wait ~19.5 s]──────────────────────────► Complete String (528 B)

Streaming (.stream().content())
  Request ──[0.2 s]──► "Our" ─► " delivery" ─► " charges" ─► ... ─► [22.8 s] ► Stream Complete
```

> **Key insight:** Streaming dramatically improves **time-to-first-content** (perceived responsiveness), even though total generation time may be the same or slightly longer. Also, chunks do **not** align to word boundaries—for example, `"INR 49"` can arrive across fragments like `" IN"`, `"R"`, `" "`, `"4"`, `"9"`.

---

## 2. How Server-Sent Events (SSE) Carry the Stream

**Server-Sent Events (SSE)** push a stream of text events over a single long-lived HTTP response with `Content-Type: text/event-stream`:

```text
data:Our

data: delivery

data: charges

```

- Each event starts with `data:` and ends with a blank line (`\n\n`).
- SSE is **one-way** (server → client), which fits chat replies where the client sends the prompt once and reads tokens back.
- **No WebFlux dependency required:** `spring-boot-starter-webmvc` already knows how to subscribe to a `Flux` returned from a controller when `produces = MediaType.TEXT_EVENT_STREAM_VALUE` (`"text/event-stream"`), and Project Reactor (`Flux`) is pulled in transitively by Spring AI.

---

## 3. Streaming Endpoints in `StreamSSEController` (`/api/v1/sse`)

In [`StreamSSEController`](src/main/java/com/maahi/com/orderdesk/controller/StreamSSEController.java), we inject `supportClient` (configured in [`ChatClientConfig`](src/main/java/com/maahi/com/orderdesk/ai/chat/ChatClientConfig.java)) using `@Qualifier("supportClient")` and expose three SSE endpoints under `/api/v1/sse`:

```java
package com.maahi.com.orderdesk.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/sse")
public class StreamSSEController {
    private final ChatClient supportClient;
    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public StreamSSEController(@Qualifier("supportClient") ChatClient supportClient) {
        this.supportClient = supportClient;
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<Flux<String>> see(@RequestParam("q") String question) {
        Flux<String> response = supportClient.prompt().user(question).stream().content();
        return ResponseEntity.ok().body(response);
    }

    // Each piece wrapped in JSON, so the browser keeps its leading space easier to handle
    @GetMapping(path = "/strearm-json", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<Flux<Map<String, String>>> streamJson(@RequestParam("q") String question) {

        Flux<Map<String, String>> response = supportClient.prompt().user(question).stream()
                .content()
                .map(output -> Map.of("text", output))
                .doOnCancel(() -> log.info(" the task was canceled as the client disconnected"));
        return ResponseEntity.ok().body(response);
    }

    @PostMapping(path = "/stream-long-json", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<Flux<Map<String, String>>> streamLongJson(@RequestBody() String text) {
        return streamJson(text);
    }
}
```

### 3.1 Plain-Text SSE Stream (`/api/v1/sse/stream`)

Calls `supportClient.prompt().user(question).stream().content()` and returns `Flux<String>` with `produces = MediaType.TEXT_EVENT_STREAM_VALUE`. Spring MVC subscribes to the `Flux` and flushes each fragment as an SSE `data:` line until the model finishes, errors, times out, or the client disconnects.

**Test with `curl -N` (`--no-buffer` disables terminal buffering):**

```bash
curl -N "http://localhost:8080/api/v1/sse/stream?q=Explain%20your%20delivery%20charges%20in%20two%20sentences."
```

**Sample Raw SSE Output:**

```text
data:Our

data: delivery

data: charges

data: are

data: IN

data:R

data: 

data:4

data:9
...
```

### 3.2 Preserving Leading Spaces with JSON Events (`/api/v1/sse/strearm-json`)

*(Note: the route path in [`StreamSSEController`](src/main/java/com/maahi/com/orderdesk/controller/StreamSSEController.java#L31) is `/api/v1/sse/strearm-json`.)*

When browsers parse plain-text SSE with `EventSource`, the SSE specification strips **one optional leading space** immediately after `data:`. Because LLM tokenizers frequently emit words with a leading space (`" delivery"`), browsers lose the spaces and glue words together:

```text
OurdeliverychargesarestructuredsuchthattheyarefreeforordersaboveINR499...
```

Wrapping each chunk in JSON (`.map(output -> Map.of("text", output))`) protects the leading space inside a JSON string (`{"text":" delivery"}`). Spring MVC serializes each `Map` via Jackson before writing the SSE frame:

```bash
curl -N "http://localhost:8080/api/v1/sse/strearm-json?q=Explain%20your%20delivery%20charges%20in%20two%20sentences."
```

**Sample Raw SSE JSON Output:**

```text
data:{"text":"Our"}

data:{"text":" delivery"}

data:{"text":" charges"}
```

### 3.3 Streaming Long Prompts via `POST` (`/api/v1/sse/stream-long-json`)

Browser `EventSource` only supports `GET` requests, which limits prompt length to URL query-string limits. Adding a `@PostMapping` that accepts `@RequestBody String text` lets clients send long complaints, pasted order histories, or multi-paragraph context in the HTTP request body and still receive the exact same JSON SSE stream:

```bash
curl -N -X POST "http://localhost:8080/api/v1/sse/stream-long-json" \
  -H "Content-Type: text/plain" \
  --data "I bought a kettle on 2 October, order ORD-1042. It arrived with a cracked lid and the box was wet. Explain your delivery charges in two sentences."
```

> **Note on hallucinated policies:** Just like blocking calls, streaming only changes **how tokens are delivered**, not **what the model knows**. Since `SUPPORT_RULES` in [`ChatClientConfig`](src/main/java/com/maahi/com/orderdesk/ai/chat/ChatClientConfig.java) defines delivery rules (and not return windows), asking about return policies will cause `qwen2.5:3b` to invent a policy unless you supply it in the prompt or via RAG/tools.

---

## 4. Consuming the Stream in a Browser (`EventSource` vs. `fetch()`)

To render live tokens on an HTML page (such as a static `src/main/resources/static/chat.html`), there are two browser patterns:

1. **`EventSource` (for `GET` endpoints):**
   ```javascript
   // JSON stream preserves leading spaces
   const source = new EventSource("/api/v1/sse/strearm-json?q=" + encodeURIComponent(question));
   source.onmessage = (event) => {
     answerEl.textContent += JSON.parse(event.data).text;
   };
   source.onerror = () => source.close(); // Prevent auto-reconnect after stream ends!
   ```
   - **Important:** When the server finishes and closes the SSE response, `EventSource` fires `onerror` and **automatically reconnects** a few seconds later—which would re-send the user's question to the LLM! Always call `source.close()` inside `onerror`.

2. **`fetch()` + `ReadableStream` (for `POST` endpoints):**
   ```javascript
   const response = await fetch("/api/v1/sse/stream-long-json", {
     method: "POST",
     headers: { "Content-Type": "text/plain" },
     body: text
   });
   const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
   let buffer = "";
   while (true) {
     const { value, done } = await reader.read();
     if (done) break;
     buffer += value;
     const events = buffer.split("\n\n");
     buffer = events.pop(); // Keep any partial event frame for the next chunk
     for (const event of events) {
       if (event.startsWith("data:")) {
         answerEl.textContent += JSON.parse(event.slice(5)).text;
       }
     }
   }
   ```
   - TCP/stream reads do not align with `\n\n` SSE event boundaries, so keep the trailing partial frame in `buffer` until the next `reader.read()`.
   - Unlike `EventSource`, `fetch()` does not auto-reconnect when `done` is `true`.

---

## 5. Handling Client Disconnects (`doOnCancel`)

If a user closes the browser tab or starts a new query mid-stream, the underlying HTTP connection closes. When Spring MVC attempts to write the next chunk, it detects the closed socket and **cancels** the `Flux`, which stops Spring AI from reading further tokens from Ollama.

In [`StreamSSEController.streamJson`](src/main/java/com/maahi/com/orderdesk/controller/StreamSSEController.java#L37), `.doOnCancel(...)` hooks into that cancellation event:

```java
.doOnCancel(() -> log.info(" the task was canceled as the client disconnected"));
```

**Test cancellation with `curl --max-time 2`:**

```bash
curl -N --max-time 2 "http://localhost:8080/api/v1/sse/strearm-json?q=Explain%20your%20delivery%20charges%20in%20two%20sentences."
```

After 2 seconds, `curl` aborts the connection and Spring Boot logs:

```text
INFO ... c.m.c.o.controller.StreamSSEController :  the task was canceled as the client disconnected
```

Use `doOnCancel()` to clean up timers, metrics, or mark partial answers as aborted.

---

## 6. Production Considerations (Proxies & Timeouts)

1. **Reverse Proxy Buffering (e.g., nginx):**
   Proxies and gzip compression often buffer the entire HTTP response before forwarding it, erasing the live-streaming experience. For streaming paths, disable buffering and compression in the proxy:
   ```nginx
   location /api/v1/sse/ {
       proxy_pass http://localhost:8080;
       proxy_buffering off;
       gzip off;
   }
   ```
   *(Spring Boot does not gzip `text/event-stream` by default—avoid adding it to `server.compression.mime-types`.)*

2. **Async Request Timeouts:**
   Spring MVC executes `Flux` responses as Servlet async requests. Tomcat's default async timeout is **30 seconds**. If long LLM streams can exceed 30 seconds, raise `spring.mvc.async.request-timeout` in `application.yaml`.

3. **Streaming Structured Output (`entity()`):**
   Spring AI does **not** stream typed Java records via `.entity(...)` directly because Jackson cannot parse a half-written JSON object mid-stream. Use `.stream().content()` for human-readable prose and `.call().entity(...)` for structured Java objects.

---

## 7. Common Traps & Session Q&As

### 7.1 Trap: Using `headers = TEXT_EVENT_STREAM_VALUE` Instead of `produces = TEXT_EVENT_STREAM_VALUE`
> **Session Discovery:** Using `@GetMapping(path = "/stream", headers = MediaType.TEXT_EVENT_STREAM_VALUE)` caused `curl -X GET ... -H 'accept: */*'` (and Swagger UI) to fail.

- **`headers = "text/event-stream"`** tells Spring MVC: *"Only match requests that contain a custom HTTP **request header** literally named `text/event-stream`."* A normal `Accept: */*` or `Accept: text/event-stream` header will **not** match, returning **404 Not Found**.
- **`produces = MediaType.TEXT_EVENT_STREAM_VALUE`** is the required attribute: it matches `*/*` or `text/event-stream`, sets the **response** `Content-Type: text/event-stream`, and instructs Spring MVC to flush each `Flux` item as an SSE `data:` frame.

### 7.2 Trap: Missing Space After `:` in `application.yaml`
In [`application.yaml`](src/main/resources/application.yaml#L12), writing `max-attempts:1` without a space makes YAML treat it as a plain scalar string instead of a key-value pair. Always leave a space after the colon: `max-attempts: 1`.

### 7.3 Trap: Testing SSE Without `curl -N` or via Swagger UI
- Without `-N` (`--no-buffer`), `curl` buffers output in memory until chunks grow or the stream finishes.
- Swagger UI also buffers the entire response body before rendering it. Use `curl -N` or a browser (`EventSource` / `fetch()`) to observe chunks arrive live.

### 7.4 Q&A: `@RestController()` vs `@RestController` — Is There Any Difference?
**No functional difference.** In Java, empty `()` on an annotation is optional when no attributes are passed—`@RestController` and `@RestController()` compile to identical bytecode.
- Its only optional attribute (`value`) sets the **Spring bean name**, not the HTTP URL path:
  ```java
  @RestController("customControllerBean") // sets bean name, NOT URL path
  @RequestMapping("/api/v1/sse")          // sets base HTTP URL path
  ```
- **Convention:** Omit empty parentheses (`@RestController`).

---

## 8. FAQs & Key Takeaways

### 8.1 Do I need Spring WebFlux to stream from Spring AI?
No. Spring MVC (`spring-boot-starter-webmvc`) streams any returned `Flux<T>` as SSE when `produces = MediaType.TEXT_EVENT_STREAM_VALUE` is set, and Reactor is already included with Spring AI.

### 8.2 Can I use Advisors with `stream()`?
Yes—any advisor implementing `StreamAdvisor` works with `.stream()`.

### 8.3 Why does `EventSource` re-send my question after finishing?
`EventSource` treats the server closing a stream as a dropped connection and automatically reconnects. Always close it in `source.onerror = () => source.close()`.

### Key Takeaways
- Use `.stream().content()` + `produces = MediaType.TEXT_EVENT_STREAM_VALUE` (never `headers = ...`) to stream tokens over SSE in Spring MVC.
- Wrap chunks in JSON (`Map.of("text", chunk)`) so browser `EventSource` parsers don't strip leading whitespace.
- Use `POST` + `fetch()` `ReadableStream` for prompts too large for URL query parameters.
- Attach `.doOnCancel(...)` to observe client disconnects, and configure reverse proxies (`proxy_buffering off; gzip off;`) and async timeouts before production.

### References
- [Spring AI Reference: ChatClient API](https://docs.spring.io/spring-ai/reference/api/chatclient.html)
- [MDN: Using Server-Sent Events (`EventSource`)](https://developer.mozilla.org/en-US/docs/Web/API/Server-sent_events/Using_server-sent_events)
- [HowToDoInJava: Spring AI Streaming Responses with Server-Sent Events](https://howtodoinjava.com/spring-ai/spring-ai-streaming-sse/)
