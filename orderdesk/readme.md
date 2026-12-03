# Spring AI Structured Output: Records, Lists, Maps & Native JSON (`OrderDesk`)

- **Tutorial Reference:** [HowToDoInJava — Spring AI Structured Output: Records, Lists and Native JSON](https://howtodoinjava.com/spring-ai/structured-output-converters/)
- **Prerequisites & Earlier Sessions:**
  - Base setup (Maven, Ollama `qwen2.5:3b`, `application.yaml`, Swagger UI): [`getting-started-withs-spring-ai-ollama-app/readme.md`](../getting-started-withs-spring-ai-ollama-app/readme.md)
  - `ChatClient` fluent API (`supportClient`, `.entity()`, `.chatResponse()`, streaming): [`spring-ai-chat-api-fluent-guide/readme.md`](../spring-ai-chat-api-fluent-guide/readme.md)
  - System prompts, `.st` templates, and few-shot evaluation: [`spring-ai-prompts-guide/readme.md`](../spring-ai-prompts-guide/readme.md)

---

## 1. How Structured Output Works (`entity()`)

Structured output lets Java code consume an LLM reply as a strongly typed **record**, **`List`**, or **`Map`** instead of parsing free-form prose. In Spring AI, `.entity(...)` combines prompt formatting (or native JSON schema constraints) with automatic Jackson deserialization.

### Two Modes in Spring AI 2.x

1. **Prompt-Based Mode (Default `.entity(Class)` / `.entity(ParameterizedTypeReference)`):**
   1. `BeanOutputConverter` inspects your Java type (`record`, enums, `@JsonPropertyDescription`, `List<T>`, or `Map<String, Object>`) and builds a JSON Schema.
   2. It appends format instructions + that JSON Schema to the end of the user message.
   3. The model responds with JSON text.
   4. `BeanOutputConverter` strips any surrounding ` ```json ` Markdown fence and uses Jackson to deserialize the JSON into your Java type.
   - *Limitation:* Because the schema is only prompt text, a model can still emit extra prose, malformed JSON, or wrong values.

2. **Provider-Native Mode (`ChatClient.EntityParamSpec::useProviderStructuredOutput`):**
   - Instead of appending schema text to the user prompt, Spring AI sends the JSON schema directly in the provider's native request parameter (for Ollama, the `format` field on `/api/chat`).
   - Ollama uses grammar/token-constrained decoding so every generated token conforms to the JSON schema (field names, JSON types, enum values, no Markdown fences).
   - *Important:* Native mode guarantees **structure**, not **factual correctness** or prose rules like word limits.

```text
Prompt-Based (.entity(Type))
  User prompt + schema instructions ──► LLM text ──► Strip ```json fence ──► Jackson ──► Java Object

Native Structured Output (.entity(Type, ChatClient.EntityParamSpec::useProviderStructuredOutput))
  User prompt (clean) + Ollama "format" schema ──► Constrained JSON ──► Jackson ──► Java Object
```

---

## 2. Project Setup & Configuration

All dependencies come from `spring-ai-starter-model-ollama` (`Spring AI 2.1.0`, `Spring Boot 4.2.0`, Java 25).

To observe `StructuredOutputValidationAdvisor` validation attempts in logs, [`application.yaml`](src/main/resources/application.yaml) sets advisor logging to `DEBUG`:

```yaml
spring:
  application:
    name: orderdesk
  ai:
    ollama:
      base-url: http://localhost:11434
      chat:
        options:
          model: qwen2.5:3b
          temperature: 0.2
logging:
  level:
    org:
      springframework:
        ai:
          chat:
            client:
              advisor: DEBUG
```

*(Note: [`pom.xml`](pom.xml) also configures `spotless-maven-plugin` with Palantir Java Format for consistent code formatting.)*

---

## 3. Defining Output Models (`TicketTriage` & `OrderLine`)

### 3.1 Support Ticket Record (`TicketTriage`)

[`TicketTriage`](src/main/java/com/maahi/com/orderdesk/model/TicketTriage.java) defines the fields, allowed enum values, and `@JsonPropertyDescription` hints included in the generated JSON Schema:

```java
package com.maahi.com.orderdesk.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

public record TicketTriage(
        @JsonPropertyDescription("Order id such as ORD-1042, or NONE if the message has none")
        String orderId,

        @JsonPropertyDescription("summarize the problem One sentence of at most 15 words")
        String Summary,

        Category category,
        Priority priority) {

    public enum Category {
        RETURN,
        DELIVERY,
        PAYMENT,
        WARRANTY,
        OTHER
    }

    public enum Priority {
        LOW,
        MEDIUM,
        HIGH
    }
}
```

- **Enums** restrict `category` and `priority` in the JSON Schema via `"enum": [...]`.
- **`@JsonPropertyDescription`** embeds field guidance directly into the JSON Schema.
- **Naming tip:** Keep Java field names consistent with prompt instructions (e.g., `summary` vs. `Summary`, since Jackson serializes record components using the exact Java property name).

### 3.2 Order Item Record (`OrderLine`)

[`OrderLine`](src/main/java/com/maahi/com/orderdesk/model/OrderLine.java) models a single product-and-quantity pair for list extraction:

```java
package com.maahi.com.orderdesk.model;

public record OrderLine(String product, int quantity) {}
```

---

## 4. `StructuredController` Endpoints (`/api/v1/struct`)

All endpoints live in [`StructuredController`](src/main/java/com/maahi/com/orderdesk/controller/StructuredController.java) under `/api/v1/struct`. You can test them via `curl` or **Swagger UI** at [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html).

### 4.1 Inspecting the Generated Format Instructions (`/api/v1/struct/format`)

Uses `BeanOutputConverter.getFormat()` directly without calling the model, so you can see the exact instructions and JSON Schema `.entity(TicketTriage.class)` appends in prompt-based mode:

```java
@GetMapping("/format")
public ResponseEntity<String> format() {
    String structFormatInstruction = new BeanOutputConverter<>(TicketTriage.class).getFormat();
    log.info("structFormatInstruction  = {}", structFormatInstruction);
    return ResponseEntity.ok().body(structFormatInstruction);
}
```

**Test:**

```bash
curl http://localhost:8080/api/v1/struct/format
```

**Sample Output:**

```text
Your response should be in JSON format. Do not include any explanations, only provide a RFC8259 compliant JSON response following this format without deviation. Do not include markdown code blocks in your response. Remove the ```json markdown from the output. Here is the JSON Schema instance your output must adhere to: ```{
  "$schema" : "https://json-schema.org/draft/2020-12/schema",
  "type" : "object",
  "properties" : {
    "Summary" : {
      "type" : "string",
      "description" : "summarize the problem One sentence of at most 15 words"
    },
    "category" : {
      "type" : "string",
      "enum" : [ "RETURN", "DELIVERY", "PAYMENT", "WARRANTY", "OTHER" ]
    },
    "orderId" : {
      "type" : "string",
      "description" : "Order id such as ORD-1042, or NONE if the message has none"
    },
    "priority" : {
      "type" : "string",
      "enum" : [ "LOW", "MEDIUM", "HIGH" ]
    }
  },
  "required" : [ "Summary", "category", "orderId", "priority" ],
  "additionalProperties" : false
}```
```

Notice that every record component appears in `"required"` and `"additionalProperties"` is `false`.

---

### 4.2 Extracting a Single Record (`/api/v1/struct/triage`)

Uses prompt-based structured output with the `TRIAGE` system prompt:

```java
@GetMapping("/triage")
public ResponseEntity<TicketTriage> triage(@RequestParam("q") String complaint) {
    TicketTriage response =
            chatClient.prompt().system(TRIAGE).user(complaint).call().entity(TicketTriage.class);
    return ResponseEntity.ok().body(response);
}
```

**Test Messages:**

```bash
# Message 1: Double payment with order ID
curl -G http://localhost:8080/api/v1/struct/triage \
  --data-urlencode "q=Hi, I paid for order ORD-1042 twice, INR 12,999 was taken two times from my card! Please fix this today."

# Message 2: Delivery inquiry without order ID
curl -G http://localhost:8080/api/v1/struct/triage \
  --data-urlencode "q=Do you deliver to Shillong?"
```

In prompt-based mode on `qwen2.5:3b`, both responses parse into valid `TicketTriage` JSON—but small models can still miss values (for example, returning `orderId: "NONE"` when `ORD-1042` was present, or classifying *"Do you deliver to Shillong?"* as `OTHER` instead of `DELIVERY`). **Valid JSON structure does not guarantee accurate extraction.**

---

### 4.3 Extracting a List of Records (`/api/v1/struct/lines`)

Because Java erases generics (`List<OrderLine>`) at runtime, pass a `ParameterizedTypeReference<List<OrderLine>>` so Spring AI asks for a JSON array and Jackson deserializes each element:

```java
@GetMapping("/lines")
public ResponseEntity<List<OrderLine>> lines(@RequestParam("msg") String message) {
    List<OrderLine> orderLineList = chatClient
            .prompt()
            .system("List every product and its quantity ")
            .user(message)
            .call()
            .entity(new ParameterizedTypeReference<List<OrderLine>>() {});

    return ResponseEntity.ok().body(orderLineList);
}
```

**Test:**

```bash
curl -G http://localhost:8080/api/v1/struct/lines \
  --data-urlencode "msg=Please send 2 steel water bottles, one yoga mat and three packs of green tea."
```

**Sample Response:**

```json
[
  {"product": "steel water bottle", "quantity": 2},
  {"product": "yoga mat", "quantity": 1},
  {"product": "green tea", "quantity": 3}
]
```

Because `quantity` is typed as `int` in [`OrderLine`](src/main/java/com/maahi/com/orderdesk/model/OrderLine.java), the model normalizes words like `"one"` and `"three"` into integers.

---

### 4.4 Extracting a Dynamic `Map<String, Object>` (`/api/v1/struct/details`)

When the keys are not known in advance, you can ask for `ParameterizedTypeReference<Map<String, Object>>`:

```java
@GetMapping("/details")
public ResponseEntity<Map<String, Object>> details(@RequestParam("msg") String message) {
    Map<String, Object> response = chatClient
            .prompt()
            .system("Extract every detail of this delivery address as key-value pairs")
            .user(message)
            .call()
            .entity(new ParameterizedTypeReference<Map<String, Object>>() {});
    return ResponseEntity.ok().body(response);
}
```

**Test:**

```bash
curl -G http://localhost:8080/api/v1/struct/details \
  --data-urlencode "msg=Flat 4B, Sunrise Apartments, 12 MG Road, near City Mall, Pune 411001. Call Ravi on 98200 12345 before coming."
```

**Why `Map<String, Object>` is risky for fixed fields:** Across repeated runs on `qwen2.5:3b`, key names drift (`Postcode`, `ZipCode`, `PinCode`) and fields like phone number or contact name may be dropped. Whenever you know the expected fields ahead of time, prefer a Java `record`.

---

### 4.5 Provider-Native Structured Output (`/api/v1/struct/triage-native`)

Enables Ollama's native `format` JSON schema constraint on a single call using `ChatClient.EntityParamSpec::useProviderStructuredOutput` (same as `spec -> spec.useProviderStructuredOutput()`):

```java
@GetMapping("/triage-native")
public ResponseEntity<TicketTriage> triageNative(@RequestParam("q") String complaint) {
    TicketTriage ticketTriage = chatClient
            .prompt()
            .system(TRIAGE)
            .user(complaint)
            .call()
            .entity(TicketTriage.class, ChatClient.EntityParamSpec::useProviderStructuredOutput);
    return ResponseEntity.ok().body(ticketTriage);
}
```

**Test:**

```bash
curl -G http://localhost:8080/api/v1/struct/triage-native \
  --data-urlencode "q=Hi, I paid for order ORD-1042 twice, INR 12,999 was taken two times from my card! Please fix this today."
```

#### Per-Call vs. Client-Wide Native Mode (`AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT`)

> **Session Q&A:** *Is `AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT` mandatory if we already pass `useProviderStructuredOutput()`?*
>
> **No—it is not mandatory.** They are two alternative ways to enable the same native structured output feature at different scopes:
> - **Per-call:** `.entity(TicketTriage.class, ChatClient.EntityParamSpec::useProviderStructuredOutput)` enables native mode only for that call—ideal when comparing prompt-based `/triage` and native `/triage-native` on the same `ChatClient`.
> - **Client-wide default:** `builder.defaultAdvisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT).build()` enables native mode for **every** `.entity(...)` call on that `ChatClient` bean without repeating the lambda. (As seen commented out in [`StructuredController`](src/main/java/com/maahi/com/orderdesk/controller/StructuredController.java#L27-L28).)

---

### 4.6 Schema Validation & Bounded Retries (`/api/v1/struct/triage-validate`)

Wraps the call with `StructuredOutputValidationAdvisor`, which validates the raw JSON text returned by the model against the `TicketTriage` JSON Schema. If validation fails, it appends the schema error and retries up to `maxRepeatAttempts` times:

```java
@GetMapping("/triage-validate")
public ResponseEntity<TicketTriage> triageValidate(@RequestParam("q") String complaint) {
    TicketTriage ticketTriage = chatClient
            .prompt()
            .system(TRIAGE)
            .user(complaint)
            .advisors(StructuredOutputValidationAdvisor.builder()
                    .outputType(TicketTriage.class)
                    .maxRepeatAttempts(2)
                    .build())
            .call()
            .entity(TicketTriage.class, ChatClient.EntityParamSpec::useProviderStructuredOutput);

    return ResponseEntity.ok().body(ticketTriage);
}
```

With `logging.level.org.springframework.ai.chat.client.advisor: DEBUG` in [`application.yaml`](src/main/resources/application.yaml), each request logs:

```text
StructuredOutputValidationAdvisor : Validating JSON output against schema. Attempts left: 2
```

- **No streaming support:** `StructuredOutputValidationAdvisor` only works on synchronous `.call()` chains, not `.stream()`.
- **Retry cost:** Each retry triggers a full LLM round trip—keep `maxRepeatAttempts` small (`1` or `2`).

---

## 5. Comparing the Modes on `qwen2.5:3b`

Benchmark results recorded in the tutorial on the two test messages (*double payment for `ORD-1042`* and *delivery inquiry to Shillong*):

| Mode | Correct Answers | Time per Call | What Went Wrong |
|---|---|---|---|
| **Format instructions** (`/triage`) | `0 of 2` | `12 to 16 s` | `ORD-1042` replaced by `NONE`; delivery question filed as `OTHER` |
| **Native output** (`/triage-native`) | `4 of 4` | `7 to 12 s` | One `summary` exceeded the 15-word description |
| **Native output + validation** (`/triage-validate`) | `2 of 2` | `7 to 9 s` | Nothing |
| **Validation without native output** | `1 of 2` | `14 s`; HTTP 500 after `29 s` | Model wrapped JSON in ` ```json ` fences; failed validation retries |

Notice that native mode was both **more accurate** and **faster** because the user message did not carry the verbose JSON schema instructions on every call and Ollama constrained decoding directly.

---

## 6. Common Traps

### 6.1 In Native Mode, Still Describe Semantics in the System Prompt
Native mode restricts the **JSON structure** (enum names, types, required keys), **not** which enum value fits the customer's meaning. Without clear `Category:` and `Order id:` guidance in `TRIAGE`, `qwen2.5:3b` picked valid enum values for the wrong reason (e.g., `PAYMENT` for a delivery question).

### 6.2 Optional Fields Get Skipped; Required Fields Get Invented
Marking a field with `@JsonProperty(required = false)` removes it from `"required"` in the schema, which often causes small models in native mode to omit it completely (returning `null` even when `ORD-1042` is in the text). Keep it required and define an explicit sentinel like `"NONE"` when absent, then validate in Java code.

### 6.3 Validation Advisor Without Native Mode Breaks on Markdown Fences
`BeanOutputConverter` strips ` ```json ` fences before Jackson parses, so plain `.entity(...)` tolerates fenced output. However, `StructuredOutputValidationAdvisor` validates the **raw text** before conversion—so a Markdown fence fails JSON parsing (`Unexpected character ('`')`) and burns through retries until failing with HTTP 500 if the final retry is also fenced. Combining `StructuredOutputValidationAdvisor` with native mode prevents fences altogether.

### 6.4 Keep Field Names Consistent Across Record, Schema, and Prompt
If the Java record defines `Summary` (capital `S`) while the `TRIAGE` prompt refers to `summary` (lowercase), or if prompt and record field names diverge, small models have to bridge the mismatch. Keep names identical everywhere.

---

## 7. FAQs & Key Takeaways

### 7.1 Do I still need `BeanOutputConverter` directly?
Rarely. `.entity(...)` creates and applies `BeanOutputConverter` automatically for records, `List<T>`, and `Map<String, Object>`. Calling `new BeanOutputConverter<>(MyRecord.class).getFormat()` is mainly useful for debugging the generated schema instructions (as in `/api/v1/struct/format`).

### 7.2 Does native structured output work with every AI provider?
No. Only providers whose Spring AI `ChatOptions` implement `StructuredOutputChatOptions` (such as Ollama and OpenAI) support native JSON schema constraints. Prompt-based `.entity(...)` works with every chat model.

### 7.3 Can `StructuredOutputValidationAdvisor` validate business rules (like database order IDs)?
No. It validates only JSON syntax and JSON Schema compliance (types, required keys, enum values). Domain checks—such as verifying `ORD-1042` exists in your database or validating refund eligibility—must happen in Java code after `.entity(...)` returns.

### 7.4 Can I stream a structured Java record?
No. `.entity(...)` needs the complete JSON payload to deserialize a valid Java object. You can stream raw JSON text with `.stream().content()` and parse after completion, but partial chunks cannot be treated as validated records.

### Key Takeaways
- Prefer **Java `record`s** over `Map<String, Object>` whenever fields are known ahead of time.
- Use `ParameterizedTypeReference<List<T>>` when extracting multiple items from one prompt.
- Combine **native structured output** (`useProviderStructuredOutput` or `AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT`) with clear system prompt instructions for reliable extraction.
- Validate **business truth** in Java code—never confuse valid JSON schema with valid business facts.

### References
- [Spring AI Reference: Structured Output Converter](https://docs.spring.io/spring-ai/reference/api/structured-output-converter.html)
- [Spring AI Reference: ChatClient API](https://docs.spring.io/spring-ai/reference/api/chatclient.html)
- [Ollama Docs: Structured Outputs](https://docs.ollama.com/capabilities/structured-outputs)
- [HowToDoInJava: Spring AI Structured Output](https://howtodoinjava.com/spring-ai/structured-output-converters/)
