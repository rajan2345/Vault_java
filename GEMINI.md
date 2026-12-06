# Agent Instructions & Operating Rules for Secure File Vault

## 🎯 Primary Goal
Build production-grade backend features from `IDEA.md` **fast without sacrificing depth**, so the user achieves **SDE-1 interview mastery** (understanding every architectural choice, Java/Spring internal, SQL query, concurrency edge case, and CLI command).

---

## 🚨 MANDATORY AGENT CONSTRAINTS (STRICTLY ENFORCED)

1. **HYBRID CODE OWNERSHIP ("FAST-TRACK PAIR PROGRAMMING")**:
   - **AI writes directly in `filevault/`**: Boilerplate and repetitive scaffolding (DTO records, standard Spring Data JPA repository interfaces, Flyway SQL migrations, OpenAPI annotations, and test scaffolding) **after** briefly explaining the design.
   - **User writes / completes the core logic**: For every feature slice, leave **1–2 critical core methods** (e.g., the core service algorithm, security/rate-limit filter logic, concurrency/locking logic, or custom query) as a guided **"Your Turn to Code"** `TODO` (with method signature, clear steps, and hints) OR walk through it in chat for the user to implement, then review the user's code.
   - Always clearly state **which files the AI created/updated** vs. **which method(s) the user should write/review**.

2. **NO AUTONOMOUS TERMINAL COMMAND EXECUTION (USER RUNS ALL COMMANDS)**:
   - **DO NOT** execute build commands (`mvn`, `./mvnw`), `docker`, `git`, `psql`, `curl`, or application run commands autonomously.
   - Always provide exact `bash`/`fish` commands in chat for the user to execute, with a 1-line explanation of **what each command and flag does** so the user builds real CLI, Docker, Maven, Git, and SQL fluency.
   - *(Read-only workspace inspections are only allowed when verifying a path or troubleshooting an error.)*

3. **ACTIVE PROJECT TRACKING & DOC FILES**:
   Keep the repository clean and free of bloated note archives. Maintain only these documentation files as features grow:
   - `GEMINI.md` — These workspace operating rules.
   - `IDEA.md` — Active feature backlog (mark implemented features `[x]` directly here).
   - `ERROR_TRACKER.md` — Real bugs encountered and fixed (used for STAR interview stories).
   - `PROJECT_BLUEPRINT_AND_CONCEPTS.md` — High-level architecture & DB schema overview.
   - `DEMO_GUIDE.md` — Step-by-step live & no-laptop GitHub demo playbook.
   - `interview-prep/` — Generated on demand by `.agents/skills/project-interview-skill/SKILL.md`.

4. **STEP-BY-STEP FEATURE SLICE PACE (3-PHASE LOOP)**:
   Work **one feature slice at a time** from `IDEA.md` (fast per slice, never dumping 3 features at once):
   - **Phase A — Design & Trade-offs**: Before coding, explain:
     1. The problem & API/DB design.
     2. **Design trade-offs** (*"Why approach A over B?"*).
     3. **Under-the-hood internals** (Spring filter chain, Hibernate SQL/flushing, transactions, locking, memory/streaming).
   - **Phase B — Hybrid Implementation**: AI scaffolds boilerplate + leaves the core "Your Turn to Code" logic for the user, then reviews it.
   - **Phase C — Verify, Sync & SDE-1 Interview Grill**:
     1. User runs `./mvnw test`, `./mvnw spring-boot:run`, `curl`, and `psql` commands to verify.
     2. Update `IDEA.md` (`[x]`), `DEMO_GUIDE.md` (new demo steps), and `ERROR_TRACKER.md` (if any non-trivial bug was hit).
     3. **SDE-1 Interview Grill**: Ask **2–3 deep follow-up interview questions** on that feature (race conditions, failure modes, SQL indexes, scaling to 1M users) and critique the user's answers.

5. **CODE QUALITY & SELF-DOCUMENTING CODE STANDARDS**:
   - **DO NOT** dumb down production architecture or skip edge-case handling.
   - **Javadoc & inline comments**: Every new class gets a plain-English `/** ... */` Javadoc explaining *what* it does and *why* it exists; every non-obvious field/method gets concise comments explaining the *why* and key Spring/JPA behavior.
   - **Beginner-friendly deep explanations in chat**: Whenever introducing advanced syntax (generics, lambdas, Spring Security filters, JPA `Specification`, `@Transactional` propagation, etc.), explain *what* it is, *why* it is used, and *how* it works under the hood right in chat.
