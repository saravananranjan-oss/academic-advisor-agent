# CLAUDE.md

AI Academic Advisor Agent — a college web app where students chat with a Claude-powered
agent that reads their academic records from MySQL, suggests semester plans, checks
graduation progress, and sends plans to a human advisor for approval.

Read `PLAN.md` for scope, use cases and the task checklist. Tick tasks in `PLAN.md`
when you finish them. `PLAN.md` and `AI_Academic_Advisor_Agent_v2.docx` share one
use-case list: UC1–UC3 are built, UC4–UC5 are future enhancements.

## Build order (important)

1. **Phase 1 — UC1 Subject suggestions.** Build this first and get it working end to end.
2. **Phase 2 — UC2 Graduation check.**
3. **Phase 3 — UC3 Plan approval** (human in the loop).

Do not start a phase, or add its tools, tables, endpoints or pages, until the previous
phase works and the user says to continue. Do not build UC4 or UC5.

## Stack

| Layer | Technology |
|---|---|
| Frontend | React 18 + Vite, React Router, Axios |
| Backend | Spring Boot 3 (Java 21), Spring Web, Spring Data JPA, Spring Security (JWT) |
| Database | MySQL 8 |
| LLM / agent | Claude via the official Anthropic Java SDK (`com.anthropic:anthropic-java`) |

## Folder layout

```
academic-advisor-agent/
├── PLAN.md
├── CLAUDE.md
├── README.md
├── backend/                      # Spring Boot (Maven)
│   └── src/main/java/edu/college/advisor/
│       ├── agent/                # AdvisorAgentService, system prompt
│       │   └── tools/            # one class per agent tool
│       ├── controller/           # REST controllers
│       ├── service/              # business logic (non-agent)
│       ├── repository/           # Spring Data JPA repositories
│       ├── entity/               # JPA entities
│       ├── dto/                  # request/response records
│       └── security/             # JWT filter, SecurityConfig
│   └── src/main/resources/
│       ├── application.properties
│       ├── schema.sql
│       └── data.sql              # sample data
├── frontend/                     # React (Vite)
│   └── src/
│       ├── api/                  # axios client, one file per resource
│       ├── pages/student/        # Chat (Phase 1), MyPlans (Phase 3)
│       ├── pages/advisor/        # PendingPlans (Phase 3)
│       ├── components/
│       └── auth/                 # login, token storage, protected routes
└── docs/                         # report material, diagrams
```

## Commands

```bash
# Backend (from backend/)
./mvnw spring-boot:run
./mvnw test

# Frontend (from frontend/)
npm install
npm run dev
npm run build

# Database
mysql -u root -p < backend/src/main/resources/schema.sql
```

Backend runs on `http://localhost:8080`, frontend on `http://localhost:5173`.

## Environment variables

| Variable | Used by | Purpose |
|---|---|---|
| `ANTHROPIC_API_KEY` | backend | Claude API key |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | backend | MySQL connection |
| `JWT_SECRET` | backend | Signing JWTs |
| `VITE_API_BASE_URL` | frontend | Backend URL |

Never hard-code secrets or commit `.env` files.

## Agent design rules (important)

- **Only the backend calls Claude.** React never calls the Claude API and never sees the API key.
- The agent lives in `backend/.../agent/AdvisorAgentService.java` and uses the SDK's
  `BetaToolRunner` for the tool loop. Do not write a custom HTTP client for Claude.
- Model: `claude-opus-5-5` by default, configurable via the `advisor.model` property
  (use a cheaper model while developing if needed).
- One class per tool in `agent/tools/`. Tool classes use Jackson annotations
  (`@JsonClassDescription`, `@JsonPropertyDescription`) for their schema and call
  repositories/services — never raw SQL in tools.
- Tools by phase:
  - Phase 1 (UC1): `GetTranscriptTool`, `SearchCoursesTool`, `CheckTimetableClashTool`
  - Phase 2 (UC2): `GetDegreeRequirementsTool`
  - Phase 3 (UC3): `SubmitPlanForApprovalTool`
- The system prompt lives in one place (`agent/SystemPrompt.java` or a resource file).
  Changes to it need a note in the PR / commit message.

## Guardrails (must not be broken)

1. **The student ID always comes from the JWT**, never from Claude's tool input or the
   request body. Tools receive the authenticated student ID from the service.
2. **Tools are read-only**, except `SubmitPlanForApprovalTool` (Phase 3), which may only
   insert a `study_plan` row with status `PENDING`.
3. **Only users with role `ADVISOR`** can change a plan to `APPROVED` or `REJECTED`
   (`PUT /api/plans/{id}`).
4. The agent must not invent courses, grades or credits — all data comes from tools.
5. Set `maxTokens` on every Claude request and rate-limit `/api/chat` per user.

If a change would weaken any of these, stop and ask first.

## Database

Tables by phase:
- Phase 1: `app_user`, `student`, `course`, `enrollment`, `timetable`, `chat_message`
- Phase 2: `degree_requirement`
- Phase 3: `study_plan`

- `study_plan.status` is one of `PENDING`, `APPROVED`, `REJECTED`.
- `chat_message.role` is `user` or `assistant`; load the last N messages as agent memory.
- Keep `schema.sql` and the JPA entities in sync. Sample data goes in `data.sql`.

## REST API

| Method | Endpoint | Role | Phase |
|---|---|---|---|
| POST | `/api/auth/login` | all | 1 |
| POST | `/api/chat` | STUDENT | 1 |
| GET | `/api/chat/history` | STUDENT | 1 |
| GET | `/api/plans/my` | STUDENT | 3 |
| GET | `/api/plans/pending` | ADVISOR | 3 |
| PUT | `/api/plans/{id}` | ADVISOR | 3 |

## Coding conventions

- Java: constructor injection, DTOs as `record`s, no entities returned from controllers.
- Use `@Transactional` on service methods that write.
- React: function components + hooks; API calls only through `src/api/`.
- Keep components small; one page per file in `pages/`.

## Testing

- Unit-test each tool against an in-memory or test MySQL database with sample data.
- Test every acceptance criterion in `PLAN.md`.
- Always include a guardrail test: a student must not be able to read another
  student's data or approve a plan.
- Agent tests that call the real Claude API cost money — mark them and run them only
  when needed; mock the Claude client for regular `./mvnw test` runs.
