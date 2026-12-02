# Repository Structure & Tutorial Workflow

This repository (`spring-ai-learning`) maintains standalone, snapshot copies of each Spring AI tutorial alongside an active working project:

- **`orderdesk/`**: Active working Spring Boot + Spring AI sandbox project. New tutorial examples and experiments are developed and tested here first.
- **Tutorial Snapshot Directories** (in the repository root): Completed tutorials are copied from `orderdesk/` into dedicated, self-contained directories so each tutorial remains runnable at its own stage:
  1. `getting-started-withs-spring-ai-ollama-app/` — Getting started with Spring AI and Ollama.
  2. `spring-ai-chat-api-fluent-guide/` — Spring AI `ChatClient` API: Fluent Chat Guide.
  3. `spring-ai-prompts-guide/` — Spring AI Prompts: System Prompt, `PromptTemplate`, and Few-Shot.

## Conventions for Agents

- **Do not create duplicate README files** (such as `readmeCopy.md` or `readmecopy.md`). Always update the existing `readme.md` directly.
- **Keep root `readme.md` in sync**: When a new tutorial snapshot directory is created from `orderdesk/`, add its link under `## Tutorials` in the root `readme.md`.
- **Cross-references**: Tutorial READMEs inside snapshot directories should link to sibling snapshot directories (e.g., `../getting-started-withs-spring-ai-ollama-app/readme.md`) for prerequisite setup rather than stale local files.
