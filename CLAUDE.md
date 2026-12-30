# CLAUDE.md

AI Academic Advisor Agent — a college web app where students chat with an LLM-powered
agent (Groq) that reads their academic records from MySQL, suggests semester plans, checks
graduation progress, and sends plans to a human advisor for approval.

Read `PLAN.md` for scope, use cases and the task checklist. Tick tasks in `PLAN.md`
when you finish them. `PLAN.md` and `AI_Academic_Advisor_Agent_v2.docx` share one
use-case list: UC1 is built, UC2–UC3 come next, UC4–UC5 are future enhancements.

## Build order (important)

1. **Phase 1 — UC1 Subject suggestions.** Done: working end to end (see README.md for the demo),
   including the fixes from the first review (time limits, core-subject warnings, memory).
2. **Phase 2 — UC2 Graduation check.**
3. **Phase 3 — UC3 Plan approval** (human in the loop).

Do not start a phase, or add its tools, tables, endpoints or pages, until the previous
phase works and the user says to continue. Do not build UC4 or UC5.

## Stack

| Layer | Technology |
|---|---|
| Frontend | React 18 + Vite, React Router, Axios |
| Backend | Spring Boot 3 (Java 17+), Spring Web, Spring Data JPA, Spring Security (JWT) |
| Database | MySQL 8 |
| LLM / agent | Groq (`openai/gpt-oss-120b`) through its OpenAI-compatible Chat Completions API, called with Spring's `RestClient` |

## Folder layout

```
academic-advisor-agent/
├── PLAN.md
├── CLAUDE.md
├── README.md
├── backend/                      # Spring Boot (Maven)
│   └── src/main/java/edu/college/advisor/
│       ├── agent/                # AdvisorAgentService, SystemPrompt, PlanVerifier (self-check)
│       │   └── tools/            # one class per agent tool
│       ├── llm/                  # LlmClient interface + GroqClient
│       ├── controller/           # REST controllers
│       ├── service/              # business logic: PlanCheckService (plan rules), AgentMemoryService, TimeLimitParser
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
# Backend (from backend/). Needs GROQ_API_KEY and DB_PASSWORD set.
./mvnw spring-boot:run
./mvnw test                                        # no Groq calls
./mvnw test -Dgroups=live -DexcludedGroups=none    # real Groq call, uses tokens

# Frontend (from frontend/)
npm install
npm run dev
npm run build

# Database: create college_db and the advisor user once (see README.md).
# schema.sql and data.sql run automatically when the backend starts.
```

Backend runs on `http://localhost:8080`, frontend on `http://localhost:5173`.

## Environment variables

| Variable | Used by | Purpose |
|---|---|---|
| `GROQ_API_KEY` | backend | Groq API key (console.groq.com) |
| `GROQ_MODEL` | backend | Optional, default `openai/gpt-oss-120b` |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | backend | MySQL connection |
| `JWT_SECRET` | backend | Signing JWTs |
| `VITE_API_BASE_URL` | frontend | Backend URL |

Never hard-code secrets or commit `.env` files.

## Agent design rules (important)

- **Only the backend calls the LLM.** React never calls Groq and never sees the API key.
- The agent loop lives in `backend/.../agent/AdvisorAgentService.java` and talks to the model
  only through the `llm/LlmClient` interface. `GroqClient` is the one implementation; keep
  provider details there so the provider can be swapped.
- Model: `openai/gpt-oss-120b` by default, set with `advisor.llm.model` / `GROQ_MODEL`.
  Groq's free tier allows about 8,000 tokens per minute and 100 requests per day: keep the
  system prompt and tool results short, because the whole conversation is sent on every step.
  `GroqClient` waits and retries on the per-minute limit and stops at once on the daily one.
- The system prompt gives the goal and the rules, not the steps: the model decides which tools
  to call and how to fix a problem. Do not add step-by-step instructions back.
- The plan rules live in code, in `service/PlanCheckService`: eligible courses only, every
  eligible core subject, no clashes, inside the student's time limits, at most 24 credits.
  `CheckTimetableClashTool` (for drafts) and `PlanVerifier` (the self-check of the final
  answer) both use it, so they cannot disagree. A plan that breaks a rule, leaves out a core
  subject without a warning, or drops a subject the student asked for without saying why goes
  back to the agent. Do not remove it.
- Memory: the last 4 chat messages, plus `agent_memory` (the last verified plan, the
  student's time limits and the core subjects they chose to drop), which `AdvisorAgentService`
  sends with every question. Only the
  backend writes `agent_memory`; tools stay read-only.
- One class per tool in `agent/tools/`, implementing `AgentTool` (name, description, JSON
  schema, `run(studentId, args)`). Tools call services/repositories — never raw SQL in tools.
- Tools by phase:
  - Phase 1 (UC1): `GetTranscriptTool`, `SearchCoursesTool`, `CheckTimetableClashTool`
  - Phase 2 (UC2): `GetDegreeRequirementsTool`
  - Phase 3 (UC3): `SubmitPlanForApprovalTool`
- The system prompt lives in one place (`agent/SystemPrompt.java` or a resource file).
  Changes to it need a note in the PR / commit message.

## Guardrails (must not be broken)

1. **The student ID always comes from the JWT**, never from the LLM's tool input or the
   request body. Tools receive the authenticated student ID from the service.
2. **Tools are read-only**, except `SubmitPlanForApprovalTool` (Phase 3), which may only
   insert a `study_plan` row with status `PENDING`.
3. **Only users with role `ADVISOR`** can change a plan to `APPROVED` or `REJECTED`
   (`PUT /api/plans/{id}`).
4. The agent must not invent courses, grades or credits — all data comes from tools.
5. Set `max_completion_tokens` on every LLM request and rate-limit `/api/chat` per user.

If a change would weaken any of these, stop and ask first.

## Database

Tables by phase:
- Phase 1: `app_user`, `student`, `course`, `enrollment`, `timetable`, `chat_message`, `agent_memory`
- Phase 2: `degree_requirement`
- Phase 3: `study_plan`

- `study_plan.status` is one of `PENDING`, `APPROVED`, `REJECTED`.
- `chat_message.role` is `user` or `assistant`; load the last N messages as agent memory.
- `agent_memory` has one row per student; "Clear chat" deletes it together with the chat.
- Keep `schema.sql` and the JPA entities in sync. Sample data goes in `data.sql`.

## REST API

| Method | Endpoint | Role | Phase |
|---|---|---|---|
| POST | `/api/auth/login` | all | 1 |
| POST | `/api/chat` | STUDENT | 1 |
| GET | `/api/chat/history` | STUDENT | 1 |
| DELETE | `/api/chat/history` | STUDENT | 1 |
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
- Agent tests that call the real Groq API use tokens: tag them `@Tag("live")` (skipped by
  default). Regular tests use `ScriptedLlm` or a mocked `LlmClient`; tests run on H2 in MySQL mode.
