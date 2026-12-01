# Getting Started with Spring AI + Ollama: OrderDesk Support Chat App

- **Tutorial Reference:** [HowToDoInJava — Getting Started with Spring AI](https://howtodoinjava.com/spring-ai/getting-started/)

---

## 1. What Does Spring AI Provide?

A large language model (LLM) generates responses from the input and context it receives. Models and hosted services are different: ChatGPT is an application, while providers expose particular models through APIs. Those APIs differ in authentication, request formats, options, and supported features.

Spring AI provides Java interfaces and provider integrations for these tasks. A Spring Boot starter adds the integration and its auto-configuration, so application code can use `ChatClient` instead of constructing raw HTTP requests for each provider.

This means moving from one provider to another usually comes down to changing the starter and a few properties, as long as the new provider supports the features your app uses.

Spring AI covers the common jobs of an AI app:

1. **Chat:** Send messages to a model and read the answer, in full or as a stream.
2. **Structured output:** Turn the model’s answer into a Java object.
3. **Retrieval-augmented generation (RAG):** Find your own documents and add them to the prompt so the model can answer from them.
4. **Tools:** Let the model ask your app to run a Java method, such as looking up an order or checking shipping eligibility.

---

## 2. Setting Up Ollama & Downloading a Model

**Ollama** is a free tool that downloads open models and runs them locally on your computer. It serves them over HTTP at `http://localhost:11434`, and Spring AI has a dedicated starter for it.

- **Install Ollama:** [https://ollama.com/download](https://ollama.com/download)

Pull the `qwen2.5:3b` model and verify it is available locally:

```bash
ollama pull qwen2.5:3b && ollama list
```

To start and test the model directly from the terminal:

```bash
ollama run qwen2.5:3b
```

---

## 3. Project Setup (`pom.xml`)

Generate the project via [Spring Initializr](https://start.spring.io/) with **Spring Web** and **Ollama (Spring AI)**, and add **SpringDoc OpenAPI Swagger UI** so you can test endpoints directly in the browser without needing external tools like Postman.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
	xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
	<modelVersion>4.0.0</modelVersion>
	<parent>
		<groupId>org.springframework.boot</groupId>
		<artifactId>spring-boot-starter-parent</artifactId>
		<version>4.2.0</version>
		<relativePath/>
	</parent>
	<groupId>com.maahi.com</groupId>
	<artifactId>orderdesk</artifactId>
	<version>0.0.1-SNAPSHOT</version>

	<properties>
		<java.version>25</java.version>
		<spring-ai.version>2.1.0</spring-ai.version>
	</properties>

	<dependencies>
		<dependency>
			<groupId>org.springframework.boot</groupId>
			<artifactId>spring-boot-starter-webmvc</artifactId>
		</dependency>
		<dependency>
			<groupId>org.springdoc</groupId>
			<artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
			<version>3.2.1</version>
		</dependency>
		<dependency>
			<groupId>org.springframework.ai</groupId>
			<artifactId>spring-ai-starter-model-ollama</artifactId>
		</dependency>
		<dependency>
			<groupId>org.springframework.boot</groupId>
			<artifactId>spring-boot-starter-webmvc-test</artifactId>
			<scope>test</scope>
		</dependency>
	</dependencies>

	<dependencyManagement>
		<dependencies>
			<dependency>
				<groupId>org.springframework.ai</groupId>
				<artifactId>spring-ai-bom</artifactId>
				<version>${spring-ai.version}</version>
				<type>pom</type>
				<scope>import</scope>
			</dependency>
		</dependencies>
	</dependencyManagement>

	<build>
		<plugins>
			<plugin>
				<groupId>org.springframework.boot</groupId>
				<artifactId>spring-boot-maven-plugin</artifactId>
			</plugin>
		</plugins>
	</build>
</project>
```

### Key Dependencies Explained

- **`spring-boot-starter-parent` (`4.2.0`):** Fixes compatible versions of Spring Boot libraries.
- **`spring-ai-bom` (`2.1.0`):** Spring AI’s Bill of Materials in `dependencyManagement` so Spring AI starters below don’t need explicit versions.
- **`spring-boot-starter-webmvc`:** Provides Spring MVC and an embedded Tomcat server so the app can serve HTTP requests.
- **`spring-ai-starter-model-ollama`:** Adds Spring AI’s chat API and Ollama auto-configuration. At startup, it registers the beans that talk to Ollama.
- **`springdoc-openapi-starter-webmvc-ui` (`3.2.1`):** Automatically generates OpenAPI docs and an interactive **Swagger UI** for faster API testing in the browser without extra tools (like Postman or HTTP clients).

---

## 4. Application Configuration (`src/main/resources/application.yaml`)

```yaml
spring:
  application:
    name: orderdesk
  ai:
    ollama:
      # Ollama runs locally on this computer; no API key is needed
      base-url: http://localhost:11434
      chat:
        options:
          model: qwen2.5:3b
          temperature: 0.2
```

### Property Breakdown

- `spring.application.name`: Names the app in startup logs.
- `spring.ai.ollama.base-url`: Address of the Ollama server (`http://localhost:11434` by default). Update this if Ollama runs on another machine.
- `spring.ai.ollama.chat.options.model`: Selects the model pulled in Section 2 (`qwen2.5:3b`).
- `spring.ai.ollama.chat.options.temperature`: Controls response randomness from `0` upward. Lower values produce more deterministic answers—`0.2` is a good starting point for a support assistant.

---

## 5. Application Entry Point (`OrderdeskApplication.java`)

```java
package com.maahi.com.orderdesk;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class OrderdeskApplication {

	public static void main(String[] args) {
		SpringApplication.run(OrderdeskApplication.class, args);
	}

}
```

---

## 6. Configuring the `ChatClient` Bean with a System Prompt (`ChatClientConfig.java`)

```java
package com.maahi.com.orderdesk.ai.chat;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ChatClientConfig {
    static final String SUPPORT_RULES = """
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
        return builder
                .defaultSystem(SUPPORT_RULES)
                .build();
    }
}
```

### How It Works

1. `SUPPORT_RULES` is the system prompt, written as a Java text block. Since the LLM knows nothing about your store, these rules provide the business facts it must follow.
2. The method name `supportClient` becomes the Spring bean name.
3. `ChatClient.Builder builder` is injected automatically by Spring using the builder configured by the Ollama starter.
4. `.defaultSystem(SUPPORT_RULES)` attaches the store rules as the system prompt for every request sent through `supportClient`.

---

## 7. Adding AI Tool Calling (`DemoTools.java`)

Spring AI tools allow the model to call Java methods in your application when it needs to compute or look up data:

```java
package com.maahi.com.orderdesk.ai.tool;

import org.springframework.ai.tool.annotation.Tool;

import java.math.BigDecimal;

public class DemoTools {

    @Tool(description = "is eligible for free shipping - if true then reliable or else false - on with in India , pass the total price here")
    boolean isFreeShipping(BigDecimal totalPrice) {
        return totalPrice.intValue() > 499;
    }
}
```

- `@Tool(description = ...)` exposes `isFreeShipping` to the LLM along with a description telling the model when to invoke it and what parameter (`totalPrice`) to pass.

---

## 8. The REST Controller (`ChatController.java`)

```java
package com.maahi.com.orderdesk.controller;

import com.maahi.com.orderdesk.ai.tool.DemoTools;
import com.maahi.com.orderdesk.model.DemoObject;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController()
@RequestMapping(path = "/api/v1")
public class ChatController {

    @Autowired
    private ChatClient supportClient;

    @GetMapping("/")
    public ResponseEntity<DemoObject> TestingApi() {
        return new ResponseEntity<>(DemoObject.value(), HttpStatus.OK);
    }

    @GetMapping("/ask")
    public ResponseEntity<String> ask(@RequestParam("q") String userInput) {

        String response = supportClient
                .prompt()
                .user(userInput)
                .tools(new DemoTools())
                .call()
                .content();
        return new ResponseEntity<>(response, HttpStatus.OK);
    }
}
```

### How `ask()` Works

The `ask()` method executes a fluent chain on `supportClient`:

1. `prompt()` starts a new chat request.
2. `user(userInput)` adds the customer’s question as the user message (the system prompt is already attached via `defaultSystem()`).
3. `tools(new DemoTools())` registers `DemoTools` so the model can invoke `isFreeShipping(...)` if needed.
4. `call()` prepares the blocking request to the model.
5. `content()` sends the request, waits for the complete answer, and returns it as a `String`.

Spring injects the `supportClient` bean into `ChatController` because it is the `ChatClient` bean defined in `ChatClientConfig`.

---

## 9. Request Flow & Testing the App

### Request Flow

```text
Browser (Swagger UI) / curl
        │
        ▼
  ChatController (/api/v1/ask?q=...)
        │
        ▼
  supportClient (ChatClient + SUPPORT_RULES + DemoTools)
        │
        ▼
  OllamaChatModel (http://localhost:11434)
        │
        ▼
  qwen2.5:3b  ──►  Response text returned to caller
```

### Option A: Fast Testing with Swagger UI (No Extra Tools Needed)

Because `springdoc-openapi-starter-webmvc-ui` is included in `pom.xml`, you can test all endpoints right from your browser without installing Postman or writing manual requests:

1. Start the Spring Boot app:
   ```bash
   ./mvnw spring-boot:run
   ```
2. Open Swagger UI in your browser:
   - [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)
3. Expand **`chat-controller`**, click **Try it out** on:
   - `GET /api/v1/` to verify the service is up.
   - `GET /api/v1/ask` and enter a question in `q` (e.g., `My order total is 350 INR in Pune. When will it arrive and is shipping free?`), then click **Execute**.

### Option B: Testing with `curl`

Check the base endpoint:

```bash
curl http://localhost:8080/api/v1/
```

Ask the assistant a question:

```bash
curl -G "http://localhost:8080/api/v1/ask" \
  --data-urlencode "q=My order total is 600 INR in Mumbai. How long does delivery take?"
```

---

## 10. Troubleshooting

### Model Is Not Pulled / Ollama Not Running

If Ollama is not running or `qwen2.5:3b` has not been downloaded yet, requests to `/api/v1/ask` will fail. Verify Ollama is running and the model is pulled:

```bash
ollama list
ollama pull qwen2.5:3b
```

### Port 8080 Is Already in Use

If another process is already using port `8080`, Spring Boot fails on startup with:

```text
APPLICATION FAILED TO START
***************************
Description:
Web server failed to start. Port 8080 was already in use.
```

Either stop the conflicting process or change the port in `application.yaml`:

```yaml
server:
  port: 8081
```

### Why Does the First Request Take So Long?

Ollama loads `qwen2.5:3b` into memory on the first request and keeps it loaded for a few minutes after the last call, so subsequent requests are much faster.
