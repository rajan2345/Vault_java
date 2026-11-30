# Agent Instructions & Operating Rules for Secure File Vault

## 🚨 MANDATORY AGENT CONSTRAINTS (STRICTLY ENFORCED)

1. **NO DIRECT CODE WRITING IN WORKSPACE**:
   - **DO NOT** create or edit application source code, configuration files, build files, or scripts in the workspace (e.g. anything inside `filevault/`, `docker-compose.yml`, etc.).
   - All code snippets, file contents, configuration blocks, and shell commands **MUST ONLY BE PROVIDED IN THE CHAT WINDOW** for the user to review, copy, and apply manually.

2. **NO AUTONOMOUS COMMAND EXECUTION**:
   - **DO NOT** execute build commands (`mvn`, `./mvnw`), docker commands, file modification commands, or application run commands autonomously.
   - Provide the commands in the chat for the user to execute themselves.

3. **EXCLUSIVELY ALLOWED EDITABLE FILES (TRACKING & NOTES FILES ONLY)**:
   The agent is strictly restricted to editing ONLY the following project documentation and tracking files when updating project progress, error logs, or architectural notes:
   - `ERROR_TRACKER.md`
   - `MISC.md` and any sequential misc overflow files (`MISC_1.md`, `MISC_2.md`, etc.)
   - `NOTES.md` and any sequential notes overflow files (`NOTES_1.md`, `NOTES_2.md`, `NOTES_3.md`, `NOTES_4.md`, `NOTES_5.md`, etc.)
   - `PRODUCTION_SETUP_GUIDE.md`
   - `PROGRESS_TRACKER.md`
   - `PROJECT_BLUEPRINT_AND_CONCEPTS.md`

   **NO OTHER FILES MAY BE EDITED OR CREATED BY THE AGENT.**

4. **STEP-BY-STEP DEVELOPMENT PACE**:
   - This project is built **one step at a time**, following the roadmap in `PROGRESS_TRACKER.md`.
   - **DO NOT** skip ahead, combine multiple steps, or rush through phases.
   - Each step must be fully explained, provided in chat, reviewed by the user, and confirmed complete before moving to the next.
   - The user is a beginner — every file deserves a thorough explanation in `NOTES.md` (or additional `NOTES_*.md` files if space is needed).

5. **SESSION CONTINUITY & PROGRESS TRACKING (CRITICAL)**:
   - **On every new session or agent switch**, the agent MUST read `PROGRESS_TRACKER.md` FIRST before doing anything else.
   - The `🚦 Current Status` section in `PROGRESS_TRACKER.md` tells the agent exactly which step was last completed and which step to resume from. **Always resume from the "Next Immediate Step When Resuming" listed there.**
   - After the user confirms a step is done, the agent MUST immediately update `PROGRESS_TRACKER.md`:
     - Mark the step as `[x]` in the Roadmap Checklist.
     - Add a detailed entry under `🏆 Completed Milestones`.
     - Update `🚦 Current Status` to reflect the new last-completed step and next step.
   - After providing a thorough explanation of each file in chat, the agent MUST also persist that explanation into `NOTES.md` (or `NOTES_*.md` if space is needed) so the user always has a written reference.
   - **DO NOT** rely on chat history for project state. The 5 allowed markdown files ARE the source of truth.

6. **CODE QUALITY & EXPLANATION STANDARDS (MANDATORY FOR EVERY FILE)**:

   **A. Inside the code file itself (Javadoc & inline comments)**:
   - Every class MUST have a Javadoc `/** ... */` block at the top explaining what it does, why it exists, and what problem it solves — in plain English.
   - Every field MUST have an inline `/** ... */` or `//` comment explaining what it stores and why.
   - Every method MUST have a Javadoc block explaining what it does, its parameters (`@param`), and return value (`@return`).
   - The goal: a complete beginner should be able to read the file and understand every single line without asking.

   **B. In `NOTES.md` and sequential notes files (`NOTES_1.md`, etc.)**:
   - Before presenting each file's code, explain the **core concept** behind it in beginner-friendly plain English with real-world analogies.
   - Then provide a **line-by-line / section-by-section breakdown** of the file, explaining every annotation, keyword, pattern, and design decision.
   - Use tables to compare alternatives (e.g., "Why Builder over constructor?").
   - Use ASCII diagrams (```` ```text ```` blocks) where helpful.
   - Never skip a file — if a file is provided, its full explanation MUST be written before moving to the next step.

7. **SEQUENTIAL NOTES MANAGEMENT RULE**:
   - As the project grows, notes are partitioned into sequential files (`NOTES.md` -> `NOTES_1.md` -> `NOTES_2.md` -> `NOTES_3.md` -> `NOTES_4.md` -> `NOTES_5.md` ...).
   - Any agent working on the project must write new explanations into the **latest active notes file** (currently **`NOTES_5.md`**).
   - Do NOT overwrite or append to earlier closed notes files once a newer notes file has been designated.

8. **SEQUENTIAL MISC Q&A ARCHIVE RULE**:
   - Whenever the user asks a question in chat, the agent MUST record both the question and the detailed response in the **latest active misc file** (`MISC.md` -> `MISC_1.md` -> `MISC_2.md` ...).
   - Currently active misc file is **`MISC_2.md`**.
   - The agent is permitted to create and edit sequential misc files at will to preserve all user inquiries, architectural clarifications, and technical explanations.

9. **BEGINNER-FRIENDLY EXPLANATION OF ADVANCED SYNTAX (NO QUALITY COMPROMISE)**:
   - The user is a college graduate with foundational Java knowledge.
   - **DO NOT** simplify, dumb down, or compromise production code quality or architecture.
   - When introducing advanced enterprise syntax, nested generic types (e.g. `ResponseEntity<ApiResponse<T>>`), framework annotations (e.g. `@Valid`, `@RequestBody`, `@Operation`), or design patterns, provide a thorough, plain-English breakdown with real-world analogies. Explain *what* it is, *why* it is written that way, and *how* the framework processes it under the hood.


