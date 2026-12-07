# Spring AI `EmbeddingModel`: Vector Embedding Example (`OrderDesk`)

- **Tutorial Reference:** [HowToDoInJava — Spring AI EmbeddingModel: Vector Embedding Example](https://howtodoinjava.com/spring-ai/vector-embedding-example/)
- **Official Spring AI Docs:** [Embeddings Model API](https://docs.spring.io/spring-ai/reference/api/embeddings.html) · [Ollama Embeddings](https://docs.spring.io/spring-ai/reference/api/embeddings/ollama-embeddings.html)
- **Prerequisites & Earlier Sessions:**
  - Base setup (Maven, Ollama `qwen2.5:3b`, `application.yaml`, Swagger UI): [`getting-started-withs-spring-ai-ollama-app/readme.md`](../getting-started-withs-spring-ai-ollama-app/readme.md)
  - `ChatClient` fluent API (`supportClient`, `summaryClient`): [`spring-ai-chat-api-fluent-guide/readme.md`](../spring-ai-chat-api-fluent-guide/readme.md)
  - System prompts, `.st` templates, and few-shot evaluation: [`spring-ai-prompts-guide/readme.md`](../spring-ai-prompts-guide/readme.md)
  - Structured output (`BeanOutputConverter`, records, lists, maps): [`spring-ai-structured-output-guide/readme.md`](../spring-ai-structured-output-guide/readme.md)
  - Streaming responses with Server-Sent Events: [`spring-ai-streaming-sse-guide/readme.md`](../spring-ai-streaming-sse-guide/readme.md)

---

## 1. What Does an Embedding Represent?

An **embedding model** converts input text into a fixed-length array of floating-point numbers (`float[]` in Spring AI). With `nomic-embed-text`, **every text**—whether 4 words or 200 words—produces a **768-dimensional vector**.

- Individual coordinates have no standalone human meaning; the vector works as a **coordinate / direction in 768D semantic space**.
- Texts with similar meaning tend to point in similar directions, letting you rank candidate policies even when a customer's question uses completely different words from the stored policy (e.g., *"send back a jacket"* matching *"You can return most items within 10 days of delivery."*).

```text
Question: "How many days do I have to send back a jacket?"
   │
   ▼ embeddingModel.embed(question)  ──► float[768] (qVec)
                                             │
   ┌─────────────────────────────────────────┼─────────────────────────────────────────┐
   ▼                                         ▼                                         ▼
"return within 10 days" (pVec0)     "free above INR 499" (pVec1)             "1-year warranty" (pVec2)
   cosine = 0.695 (Top Match)          cosine = 0.421                           cosine = 0.419
```

---

## 2. Pulling the Embedding Model & Configuring `OrderDesk`

Chat models (`qwen2.5:3b`) are trained to generate text, whereas embedding models (`nomic-embed-text`) are trained to map text meaning into vector space (and are much smaller/faster: ~274 MB vs. ~1.9 GB).

### 2.1 Pull `nomic-embed-text` in Ollama

```bash
ollama pull nomic-embed-text
ollama list
```

### 2.2 Configure `application.yaml`

`spring-ai-starter-model-ollama` in [`pom.xml`](pom.xml#L44-L47) auto-configures an `OllamaEmbeddingModel` bean implementing Spring AI's `EmbeddingModel` interface. In [`application.yaml`](src/main/resources/application.yaml#L4-L14), set `spring.ai.ollama.embedding.options.model` explicitly alongside the chat model:

```yaml
spring:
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
```

> **Important:** Without `spring.ai.ollama.embedding.options.model: nomic-embed-text`, Spring AI defaults to `mxbai-embed-large` and fails with an HTTP `404` from Ollama if that model hasn't been pulled.

---

## 3. Generating & Comparing Vectors (`EmbeddingController`)

[`EmbeddingController`](src/main/java/com/maahi/com/orderdesk/controller/EmbeddingController.java) injects `EmbeddingModel` directly (provider-agnostic interface) and exposes two endpoints under `/api/v1/embedding`:

```java
package com.maahi.com.orderdesk.controller;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/embedding")
public class EmbeddingController {
    private final EmbeddingModel embeddingModel;

    public EmbeddingController(EmbeddingModel embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    @GetMapping("/embed")
    public ResponseEntity<Map<String, String>> getVectorsForAText(@RequestParam String text) {
        float[] vector = embeddingModel.embed(text);
        return ResponseEntity.ok()
                .body(Map.of(
                        "vector-dimensions",
                        String.valueOf(vector.length),
                        "vector-first_five",
                        Arrays.toString(Arrays.copyOf(vector, 5))));
    }

    public record SentenceScore(String sentence, double score) {}

    static final List<String> POLICY_SENTENCES = List.of(
            "You can return most items within 10 days of delivery.",
            "Delivery is free for orders above INR 499.",
            "Electronics come with a 1-year manufacturer warranty.",
            "Cash on delivery is available for orders up to INR 5,000.");

    @GetMapping("/similar")
    public ResponseEntity<List<SentenceScore>> similar(@RequestParam("q") String question) {
        float[] questionVector = embeddingModel.embed(question);
        List<float[]> sentenceVectors = embeddingModel.embed(POLICY_SENTENCES);

        List<SentenceScore> sentenceScoreList = POLICY_SENTENCES.stream()
                .map(s -> new SentenceScore(
                        s, cosineSimilarity(questionVector, sentenceVectors.get(POLICY_SENTENCES.indexOf(s)))))
                .sorted(Comparator.comparingDouble(SentenceScore::score).reversed())
                .toList();
        return ResponseEntity.ok().body(sentenceScoreList);
    }

    static double cosineSimilarity(float[] a, float[] b) {
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        return Math.round(dot / (Math.sqrt(normA) * Math.sqrt(normB)) * 1000) / 1000.0;
    }
}
```

### Key Methods Used
- `embeddingModel.embed(String)` — embeds a single input string into `float[768]`.
- `embeddingModel.embed(List<String>)` — batches all four `POLICY_SENTENCES` in one Ollama request and returns `List<float[]>` in the exact input order.

---

## 4. Testing with `curl` & Swagger UI

Start Ollama, launch `orderdesk` (`./mvnw spring-boot:run`), and test via Swagger UI (`http://localhost:8080/swagger-ui/index.html`) or `curl`:

### 4.1 Inspect Embedding Dimensions (`/api/v1/embedding/embed`)

```bash
curl -G "http://localhost:8080/api/v1/embedding/embed" \
  --data-urlencode "text=Can I return my shoes?"
```

**Sample Response:**
```json
{
  "vector-dimensions": "768",
  "vector-first_five": "[0.009801908, 0.036733013, -0.14798075, 0.0013313601, 0.017620461]"
}
```

### 4.2 Rank Policy Sentences by Semantic Similarity (`/api/v1/embedding/similar`)

```bash
# Phrased without the word "return"
curl -G "http://localhost:8080/api/v1/embedding/similar" \
  --data-urlencode "q=How many days do I have to send back a jacket?"

# Payment phrasing
curl -G "http://localhost:8080/api/v1/embedding/similar" \
  --data-urlencode "q=Can I pay in cash when the parcel arrives?"
```

**Sample Response:**
```json
[
  { "sentence": "You can return most items within 10 days of delivery.", "score": 0.695 },
  { "sentence": "Delivery is free for orders above INR 499.", "score": 0.421 },
  { "sentence": "Electronics come with a 1-year manufacturer warranty.", "score": 0.419 },
  { "sentence": "Cash on delivery is available for orders up to INR 5,000.", "score": 0.417 }
]
```

*(Note: In a real application with many documents, you embed policy chunks once and store them in a `VectorStore` rather than re-embedding `POLICY_SENTENCES` on every request.)*

---

## 5. Session Notes & Q&A

### Q: Why use `cosineSimilarity(float[] a, float[] b)` in `EmbeddingController`?

An embedding model (`nomic-embed-text`) converts any text into a 768-number `float[]` vector representing its meaning as a direction in 768-dimensional space. `cosineSimilarity` measures how closely two vectors point in the **same direction**:

$$\text{cosineSimilarity}(a, b) = \frac{a \cdot b}{\|a\|\|b\|} = \frac{\sum_{i=0}^{n-1} a_i b_i}{\sqrt{\sum_{i=0}^{n-1} a_i^2} \cdot \sqrt{\sum_{i=0}^{n-1} b_i^2}}$$

1. **Part-by-part breakdown:**
   - `dot += a[i] * b[i]`: Dot product — larger when both vectors have strong values in the same dimensions.
   - `Math.sqrt(normA) * Math.sqrt(normB)`: Product of the two vector lengths (Euclidean norms). Dividing by this normalizes out vector magnitude so **only the angle/direction matters**.
   - `Math.round(... * 1000) / 1000.0`: Rounds the score to 3 decimal places (e.g., `0.695`).
2. **Why use cosine similarity (instead of keyword search or raw dot product)?**
   - **Matches meaning without exact keywords:** *"How many days do I have to send back a jacket?"* still ranks *"You can return most items within 10 days of delivery."* highest (`0.695`).
   - **Length-independent:** Because vectors are normalized, a short customer question can match a longer policy sentence fairly.
   - **No Vector DB required for a few sentences:** For 4 policy sentences, 8 lines of plain Java make semantic ranking transparent without adding ChromaDB/pgvector yet (for large datasets, a `VectorStore` handles storage and similarity indexing).
3. **Score range & caveat:** Ranges from `-1.0` (opposite) to `1.0` (identical meaning). A score like `0.695` is a **relative ranking metric**, not a percentage probability—always compare scores using the same embedding model and tune your relevance threshold on real queries.

---

## 6. Common Traps & Best Practices

1. **Mixing Two Embedding Models:** Different models produce different vector dimensions and incompatible coordinate spaces (e.g., `nomic-embed-text` outputs `768` floats, OpenAI `text-embedding-3-small` outputs `1536`). Always embed stored documents and incoming queries with the **same** model, and re-embed stored documents whenever you change models.
2. **Treating Cosine Scores as Probabilities:** `0.695` does **not** mean "69.5% likely to be right"—unrelated sentences in the example still scored ~`0.42`. Test similarity thresholds against your actual corpus and queries before dropping low matches.
3. **Long Texts Lose Detail:** A single vector averages an entire input; long multi-topic pages dilute retrieval accuracy and get truncated past the model's token limit. Split documents into focused chunks before embedding.
4. **Swapping Providers Without Changing Java Code:** Because [`EmbeddingController`](src/main/java/com/maahi/com/orderdesk/controller/EmbeddingController.java) depends only on `EmbeddingModel`, switching from Ollama to OpenAI only requires changing the starter dependency and properties—zero controller changes (aside from re-indexing any stored vectors).
5. **Local Privacy:** With Ollama, both the raw text and generated vectors stay completely on your local machine.

---

## 7. References

- [HowToDoInJava: Spring AI EmbeddingModel: Vector Embedding Example](https://howtodoinjava.com/spring-ai/vector-embedding-example/)
- [Spring AI Reference: Embeddings Model API](https://docs.spring.io/spring-ai/reference/api/embeddings.html)
- [Spring AI Reference: Ollama Embeddings](https://docs.spring.io/spring-ai/reference/api/embeddings/ollama-embeddings.html)
- [Ollama Library: `nomic-embed-text`](https://ollama.com/library/nomic-embed-text)
