# Repository Structure & Tutorial Workflow

This repository (`spring-ai-learning`) maintains standalone, snapshot copies of each Spring AI tutorial alongside an active working project:

- **`orderdesk/`**: Active working Spring Boot + Spring AI sandbox project. New tutorial examples and experiments are developed and tested here first.
- **Tutorial Snapshot Directories** (in the repository root): Completed tutorials are copied from `orderdesk/` into dedicated, self-contained directories so each tutorial remains runnable at its own stage:
  1. `getting-started-withs-spring-ai-ollama-app/` — Getting started with Spring AI and Ollama.
  2. `spring-ai-chat-api-fluent-guide/` — Spring AI `ChatClient` API: Fluent Chat Guide.
  3. `spring-ai-prompts-guide/` — Spring AI Prompts: System Prompt, `PromptTemplate`, and Few-Shot.
  4. `spring-ai-structured-output-guide/` — Spring AI Structured Output: Records, Lists, Maps & Native JSON.
  5. `spring-ai-streaming-sse-guide/` — Spring AI Streaming Responses with Server-Sent Events.
  6. `spring-ai-chat-memory-guide/` — Spring AI Chat Memory: Keep Conversation History.
  7. `spring-ai-session-memory-guide/` — Spring AI Session Memory.
  8. `spring-ai-vector-embedding-guide/` — Spring AI EmbeddingModel: Vector Embedding Example.
  9. `spring-ai-vector-store-guide/` — Spring AI VectorStore: SimpleVectorStore and ChromaDB.
  10. `spring-ai-pgvectorstore-guide/` — Spring AI PgVectorStore: PostgreSQL Vector Search.
  11. `spring-ai-rag-advisors-guide/` — Spring AI RAG Advisors: QuestionAnswerAdvisor & RetrievalAugmentationAdvisor.
  12. `spring-ai-knowledge-assistant-guide/` — Building a Knowledge Assistant with Spring AI (`knowledge-base-starter`, tests pending).
  13. `spring-ai-tool-calling-guide/` — Spring AI Tool Calling: Let the Model Call Java Methods (`@Tool`).
  14. `spring-ai-existing-rest-apis-guide/` — Connect Spring AI to Existing REST APIs and Services (reference notes only).

## Tutorial Session Lifecycle (For All AI Agents)

1. **Session Start** (when the user starts a new session on `<topic>`):
   - Create/checkout a feature branch from `main` named `feature/<topic_slug>`.
   - Create an empty `orderdesk/readmeCopy.md` as the active session draft & Q&A tracker (leaving `orderdesk/readme.md` intact until session completion).
   - Do **not** write the tutorial code proactively—wait for the user to code and ask questions.
2. **During Session** (when the user asks questions or shares notes):
   - Answer in chat **and** append the Q&A (question + concise takeaway/snippet) to `orderdesk/readmeCopy.md`.
3. **Session Completion** (when the user says *"completed session"* or *"create snapshot"*):
   - Inspect all code/resources in `orderdesk/` plus `orderdesk/readmeCopy.md` and any tutorial URLs provided.
   - Finalize `orderdesk/readmeCopy.md` into a polished tutorial guide, then **move** `orderdesk/readmeCopy.md` → `orderdesk/readme.md` (never leave `readmeCopy.md` in `orderdesk/` or any snapshot).
   - Copy `orderdesk/` (excluding `.idea/`, `target/`, `HELP.md`) into `../<topic-slug>/`, verify both compile (`./mvnw test-compile`), and update `../readme.md`, `../AGENTS.md`, and `orderdesk/AGENTS.md`.

## Conventions for Agents

- **No leftover `readmeCopy.md` in snapshots or `main`**: `orderdesk/readmeCopy.md` is strictly a temporary in-session draft file; always move it to `orderdesk/readme.md` upon completion.
- **Keep root `readme.md` in sync**: When a new tutorial snapshot directory is created from `orderdesk/`, add its link under `## Tutorials` in the root `readme.md`.
- **Cross-references**: Tutorial READMEs inside snapshot directories should link to sibling snapshot directories (e.g., `../getting-started-withs-spring-ai-ollama-app/readme.md`) for prerequisite setup rather than stale local files.
