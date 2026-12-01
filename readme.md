# Spring AI Tutorials

## What is Spring AI ?

The Spring AI project aims to streamline the development of applications that incorporate artificial intelligence functionality without unnecessary complexity.

Spring AI provides abstractions that serve as the foundation for developing AI applications. These abstractions have multiple implementations, enabling easy component swapping with minimal code changes.

Spring AI provides abstractions that serve as the foundation for developing AI applications. These abstractions have multiple implementations, enabling easy component swapping with minimal code changes.
Spring AI provides the following features:
Portable API support across AI providers for Chat, text-to-image, and Embedding models. Both synchronous and streaming API options are supported. Access to model-specific features is also available.
Support for all major AI Model providers such as Anthropic, OpenAI, Microsoft, Amazon, Google, and Ollama. Supported model types include:
Chat Completion
Embedding
Text to Image
Audio Transcription
Text to Speech
Moderation
Structured Outputs - Mapping of AI Model output to POJOs.
Support for all major Vector Database providers such as Apache Cassandra, Azure Vector Search, Chroma, Elasticsearch, GemFire, MariaDB, Milvus, MongoDB Atlas, Neo4j, OpenSearch, Oracle, PostgreSQL/PGVector, Pinecone, Qdrant, Redis, Typesense and Weaviate.
Portable API across Vector Store providers, including a novel SQL-like metadata filter API.
Tools/Function Calling - Permits the model to request the execution of client-side tools and functions, thereby accessing necessary real-time information as required and taking action.
Observability - Provides insights into AI-related operations.
Document ingestion ETL framework for Data Engineering.
AI Model Evaluation - Utilities to help evaluate generated content and protect against hallucinated response.
MCP (Model Context Protocol) - Seamless integration for building AI applications that consume MCP servers or expose Spring-based services to the AI ecosystem.
Spring Boot Auto Configuration and Starters for AI Models and Vector Stores.
ChatClient API - Fluent API for communicating with AI Chat Models, idiomatically similar to the WebClient and RestClient APIs.
Advisors API - Encapsulates recurring Generative AI patterns, transforms data sent to and from Language Models (LLMs), and provides portability across various models and use cases.
Support for Chat Conversation Memory and Retrieval Augmented Generation (RAG).
This feature set lets you implement common use cases, such as “Q&A over your documentation” or “Chat with your documentation.”

[spring ai documentation](https://docs.spring.io/spring-ai/reference/index.html)
[spring ai tut from howToDoInJava](https://howtodoinjava.com/series/spring-ai-tutorial/)

1. [getting started with spring ai and Ollama a small app](./getting-started-withs-spring-ai-ollama-app/readme.md)
