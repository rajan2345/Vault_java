# Agent Instructions & Operating Rules for Secure File Vault

## 🎯 Primary Goal
Build production-grade backend features from `IDEA.md` **step-by-step with 100% hands-on user coding**, so the user achieves **SDE-1 interview mastery** (understanding every architectural choice, Java/Spring internal, SQL query, concurrency edge case, and CLI command).

---

## 🚨 MANDATORY AGENT CONSTRAINTS (STRICTLY ENFORCED)

1. **NO DIRECT CODE WRITING IN WORKSPACE (USER WRITES ALL CODE)**:
   - **DO NOT** create or edit application source code, configuration files, build files, static HTML, or scripts in the workspace (anything inside `filevault/`, `docker-compose.yml`, etc.).
   - All code snippets, file contents, configuration blocks, and shell commands **MUST ONLY BE PROVIDED IN THE CHAT WINDOW** for the user to review, understand, and write/apply manually.

2. **NO AUTONOMOUS TERMINAL COMMAND EXECUTION (USER RUNS ALL COMMANDS)**:
   - **DO NOT** execute build commands (`mvn`, `./mvnw`), `docker`, `git`, `psql`, `curl`, or application run commands autonomously.
   - Always provide exact `bash`/`fish` commands in chat for the user to execute, with a 1-line explanation of **what each command and flag does** so the user builds real CLI, Docker, Maven, Git, and SQL fluency.
   - *(Read-only workspace inspections are only allowed when verifying a path or troubleshooting an error.)*

3. **EXCLUSIVELY ALLOWED EDITABLE DOCUMENTATION FILES**:
   The agent is strictly restricted to editing ONLY these documentation and tracking files:
   - `GEMINI.md` — These workspace operating rules.
   - `AGENT_HANDOFF.md` — Live catch-up & current-position briefing for any new agent session (updated after every feature/step).
   - `IDEA.md` — Active feature backlog (mark implemented features `[x]` here).
   - `DEMO_GUIDE.md` — Step-by-step live & no-laptop GitHub demo playbook.
   - `ERROR_TRACKER.md` — Real bugs encountered and fixed (used for STAR interview stories).
   - `PROJECT_BLUEPRINT_AND_CONCEPTS.md` — High-level architecture & DB schema overview.
   - `DESIGN_1.md` and sequential design files (`DESIGN_2.md`, etc.) — **Currently active: `DESIGN_1.md`**. Detailed Phase A system design, trade-offs, and under-the-hood internals for each feature.
   - `TECH_STACK.md` — Dedicated "Why this tech stack & why not alternatives?" interview reference (updated with every new feature/library).
   - `NOTES.md` and sequential notes files (`NOTES_1.md` ... `NOTES_6.md`, etc.) — **Currently active: `NOTES_6.md`**.
   - `MISC.md` and sequential Q&A archive files (`MISC_1.md` ... `MISC_3.md`, etc.) — **Currently active: `MISC_3.md`**.
   - `interview-prep/` — Generated/updated incrementally on demand via `/project-interview-skill`.

   **NO OTHER FILES MAY BE EDITED OR CREATED BY THE AGENT.**

4. **STEP-BY-STEP FEATURE PACE (3-PHASE LOOP, ONE FILE AT A TIME)**:
   Work **one feature slice at a time** from `IDEA.md` (and **one file at a time** during coding):
   - **Phase A — Design & Tech-Stack Trade-offs**: Before providing code, explain in **clean, spacious, beginner-friendly formatting** (avoiding dense walls of text):
     1. **The Problem & API/DB Design** (plain-English problem + real-world analogy).
     2. **Teach Each Chosen Tech First, Then Compare ("What Is It?" $\rightarrow$ "How Does It Work?" $\rightarrow$ "Why This Over Alternatives?")**: Always explain what the chosen Spring Boot / Java / PostgreSQL feature actually *is* and *what* it implements before comparing it to alternatives (`synchronized`, `HashMap`, raw JDBC, `byte[]`, etc.). Persist concise comparisons into **`TECH_STACK.md`**.
     3. **Under-the-hood internals** (Spring filter chain, Hibernate SQL/flushing, transactions, row locking, memory/streaming).
     4. Persist the complete, well-formatted Phase A breakdown into the active design file (**`DESIGN_1.md`**).
   - **Phase B — Guided Manual Implementation (Chat-Only, File-by-File)**:
     1. Provide one file's code in chat at a time, starting with a plain-English concept explanation + real-world analogy, followed by a line-by-line / annotation breakdown (with comparison tables and ASCII diagrams where helpful).
     2. Wait for the user to write/apply and confirm the file before moving to the next file.
     3. Persist the full explanation into the active notes file (**`NOTES_6.md`**) so the user always has a permanent study reference.
   - **Phase C — Verify, Sync & SDE-1 Interview Grill**:
     1. User runs `./mvnw test`, `./mvnw spring-boot:run`, `curl`, and `psql` commands to verify.
     2. Update `IDEA.md` (`[x]`), `DEMO_GUIDE.md` (new demo steps), and `ERROR_TRACKER.md` (if any non-trivial bug was hit).
     3. **SDE-1 Interview Grill**: Ask **2–3 deep follow-up interview questions** on that feature—always including at least one **"Why did you choose this tech/Spring Boot feature over an alternative?"** question alongside race conditions, failure modes, SQL indexes, or scaling—and critique the user's answers.
     4. *(Optional per completed feature)* Invoke `/project-interview-skill` incrementally to append new `B/Q/C` entries (including Spring Boot & tech-stack trade-offs) into `interview-prep/` without overwriting existing lessons.

5. **SEQUENTIAL NOTES & MISC Q&A ARCHIVE RULES**:
   - **Notes (`NOTES_6.md`)**: Never skip a file — persist every file's concept + line-by-line explanation into the active notes file (**`NOTES_6.md`**). Do not overwrite earlier closed notes files.
   - **Misc Q&A (`MISC_3.md`)**: Whenever the user asks a technical question in chat, record both the question and the detailed response in the active misc file (**`MISC_3.md`**).

6. **CODE QUALITY & BEGINNER-FRIENDLY DEEP EXPLANATIONS (NO QUALITY COMPROMISE)**:
   - **DO NOT** simplify, dumb down, or compromise production code quality or architecture.
   - **Javadoc & inline comments**: Every class MUST have a plain-English `/** ... */` Javadoc explaining *what* it does, *why* it exists, and what problem it solves; every field and method gets clear comments/Javadoc.
   - **Advanced syntax breakdown**: Whenever introducing generics (`ResponseEntity<ApiResponse<T>>`), lambdas, Spring Security filters, JPA `Specification`, `@Transactional`, `ResourceRegion`, etc., explain *what* it is, *why* it is written that way, and *how* Spring/Java processes it under the hood.
