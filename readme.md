# Spring AI Tutorials

## What is Spring AI?

The Spring AI project aims to streamline the development of applications that incorporate artificial intelligence functionality without unnecessary complexity.

Spring AI provides abstractions that serve as the foundation for developing AI applications. These abstractions have multiple implementations, enabling easy component swapping with minimal code changes.

## Key Features

Spring AI provides the following features:

- **Portable API Support:** Across AI providers for Chat, text-to-image, and Embedding models. Both synchronous and streaming API options are supported. Access to model-specific features is also available.
- **Major AI Model Providers:** Support for Anthropic, OpenAI, Microsoft, Amazon, Google, and Ollama. Supported model types include:
  - Chat Completion
  - Embedding
  - Text to Image
  - Audio Transcription
  - Text to Speech
  - Moderation
- **Structured Outputs:** Mapping of AI Model output to POJOs.
- **Major Vector Database Providers:** Support for Apache Cassandra, Azure Vector Search, Chroma, Elasticsearch, GemFire, MariaDB, Milvus, MongoDB Atlas, Neo4j, OpenSearch, Oracle, PostgreSQL/PGVector, Pinecone, Qdrant, Redis, Typesense, and Weaviate.
- **Portable Vector Store API:** Portable API across Vector Store providers, including a novel SQL-like metadata filter API.
- **Tools/Function Calling:** Permits the model to request the execution of client-side tools and functions, thereby accessing necessary real-time information as required and taking action.
- **Observability:** Provides insights into AI-related operations.
- **Data Engineering:** Document ingestion ETL framework for Data Engineering.
- **AI Model Evaluation:** Utilities to help evaluate generated content and protect against hallucinated responses.
- **MCP (Model Context Protocol):** Seamless integration for building AI applications that consume MCP servers or expose Spring-based services to the AI ecosystem.
- **Spring Boot Auto-Configuration:** Auto-configuration and starters for AI Models and Vector Stores.
- **ChatClient API:** Fluent API for communicating with AI Chat Models, idiomatically similar to the `WebClient` and `RestClient` APIs.
- **Advisors API:** Encapsulates recurring Generative AI patterns, transforms data sent to and from Language Models (LLMs), and provides portability across various models and use cases.
- **Chat Memory & RAG:** Support for Chat Conversation Memory and Retrieval Augmented Generation (RAG).

This feature set lets you implement common use cases, such as *"Q&A over your documentation"* or *"Chat with your documentation."*

## References

- [Spring AI Documentation](https://docs.spring.io/spring-ai/reference/index.html)
- [Spring AI Tutorial from HowToDoInJava](https://howtodoinjava.com/series/spring-ai-tutorial/)

## Tutorials

1. [Getting started with Spring AI and Ollama (a small app)](./getting-started-withs-spring-ai-ollama-app/readme.md)
2. [Spring AI `ChatClient` API: Fluent Chat Guide](./spring-ai-chat-api-fluent-guide/readme.md)
3. [Spring AI Prompts: System Prompt, `PromptTemplate`, and Few-Shot](./spring-ai-prompts-guide/readme.md)
4. [Spring AI Structured Output: Records, Lists, Maps & Native JSON](./spring-ai-structured-output-guide/readme.md)
5. [Spring AI Streaming Responses with Server-Sent Events](./spring-ai-streaming-sse-guide/readme.md)
6. [Spring AI Chat Memory: Keep Conversation History](./spring-ai-chat-memory-guide/readme.md)
7. [Spring AI Session Memory](./spring-ai-session-memory-guide/readme.md)
8. [Spring AI EmbeddingModel: Vector Embedding Example](./spring-ai-vector-embedding-guide/readme.md)
9. [Spring AI Vector Store: SimpleVectorStore and ChromaDB](./spring-ai-vector-store-guide/readme.md)
10. [Spring AI PgVectorStore: PostgreSQL Vector Search](./spring-ai-pgvectorstore-guide/readme.md)
11. [Spring AI RAG Advisors: QuestionAnswerAdvisor & RetrievalAugmentationAdvisor](./spring-ai-rag-advisors-guide/readme.md)
12. [Building a Knowledge Assistant with Spring AI (`knowledge-base-starter` — Tests Pending)](./spring-ai-knowledge-assistant-guide/readme.md)
13. [Spring AI Tool Calling: Let the Model Call Java Methods (`@Tool`)](./spring-ai-tool-calling-guide/readme.md)
14. [Connect Spring AI to Existing REST APIs and Services (Reference Notes)](./spring-ai-existing-rest-apis-guide/readme.md)
