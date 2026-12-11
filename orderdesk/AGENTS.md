# Workspace Context (`orderdesk`)

`orderdesk/` is the **active working sandbox** inside the parent `spring-ai-learning` repository.

- Completed tutorials are archived as standalone copies in the parent directory (`../`):
  - `../getting-started-withs-spring-ai-ollama-app/`
  - `../spring-ai-chat-api-fluent-guide/`
  - `../spring-ai-prompts-guide/`
  - `../spring-ai-structured-output-guide/`
  - `../spring-ai-streaming-sse-guide/`
  - `../spring-ai-chat-memory-guide/`
  - `../spring-ai-session-memory-guide/`
  - `../spring-ai-vector-embedding-guide/`
  - `../spring-ai-vector-store-guide/`
  - `../spring-ai-pgvectorstore-guide/`
  - `../spring-ai-rag-advisors-guide/`
  - `../spring-ai-knowledge-assistant-guide/`
  - `../spring-ai-tool-calling-guide/`
  - `../spring-ai-existing-rest-apis-guide/`
- When referencing prerequisite/base setup from an earlier tutorial, link to its archived directory (e.g., `../getting-started-withs-spring-ai-ollama-app/readme.md`).

---

## Tutorial Session Workflow (For All AI Agents)

Follow this 3-phase workflow whenever the user starts, works through, or completes a tutorial session in `orderdesk/`:

### Phase 1: Session Start
Triggered when the user says they are starting a new session (e.g., *"start a new session on `<topic>`"* or *"moving to next session on `<topic>`"*):
1. **Create a feature branch** from `main` named `feature/<topic_slug>` (e.g., `feature/spring_ai_structured_output` or `feature/structured-output-guide`). If the branch already exists and is checked out, stay on it.
2. **Create an empty draft file** `orderdesk/readmeCopy.md` (do **not** overwrite `orderdesk/readme.md` yet—it holds the previous session's finished guide until this session completes).
3. **Wait for the user to code**: Do **not** implement the tutorial code proactively unless the user explicitly asks you to write code.

### Phase 2: During the Session (Q&A Tracking)
Triggered whenever the user asks questions, shares doubts, or pastes notes/URLs while coding:
1. Answer the question clearly and concisely in chat.
2. **Track the Q&A in `orderdesk/readmeCopy.md`**: Append the question and a clear, concise explanation/code snippet under a `## Session Notes & Q&A` section in `orderdesk/readmeCopy.md` so no learnings are lost.

### Phase 3: Session Completion & Snapshot
Triggered when the user says *"completed session"* (or *"finish session"* / *"complete readme and create snapshot"*):
1. **Review the actual workspace**: Inspect all new/modified files in `orderdesk/src/`, `pom.xml`, `application.yaml`, any tutorial URLs shared, and all tracked notes/Q&As in `orderdesk/readmeCopy.md`.
2. **Finalize the guide in `orderdesk/readmeCopy.md`**: Polish it into a complete, self-contained tutorial README matching the style of earlier snapshots (overview, architecture/flow, code snippets matching actual `orderdesk` classes and endpoints, Swagger/`curl` test examples, tracked Q&As integrated cleanly, common traps/FAQs, references, and cross-links to `../<previous-snapshot>/readme.md`).
3. **Replace `readme.md` (no leftover duplicate)**: Move `orderdesk/readmeCopy.md` → `orderdesk/readme.md`. Never leave `readmeCopy.md` or `readmecopy.md` in `orderdesk/` or in any snapshot directory.
4. **Create the standalone snapshot** in `../<topic-slug>/` by copying `orderdesk/` while excluding `.idea/`, `target/`, `HELP.md`, and any temporary files.
5. **Verify builds**: Run `./mvnw test-compile` in `orderdesk/` and `./mvnw -f ../<topic-slug>/pom.xml test-compile` on the snapshot.
6. **Sync repository indexes**:
   - Add the new snapshot link under `## Tutorials` in `../readme.md`.
   - Add the new snapshot directory to `../AGENTS.md` and `orderdesk/AGENTS.md`.
