# AI Academic Advisor Agent

A college web app where a student chats with an AI agent that reads their records from MySQL
and suggests next semester's subjects.

**Built so far: Phase 1, UC1 Subject suggestions.** UC2 (graduation check) and UC3 (advisor
approval) come later. See `PLAN.md`.

## Live demo

| Part | Address |
|---|---|
| Website (Vercel) | https://academic-advisor-agent.vercel.app |
| Backend health check (Render) | https://academic-advisor-backend-aahs.onrender.com/api/health |

Log in as `arun` or `divya`; ask the project team for the demo password. The backend runs on
Render's free plan and sleeps when idle: open the health check about 2 minutes before a demo and
wait for `{"status":"UP"}`. How it is deployed: [docs/DEPLOY.md](docs/DEPLOY.md).

| Layer | Technology |
|---|---|
| Frontend | React 18 + Vite (`frontend/`) |
| Backend + agent | Spring Boot 3.5, Java 17+ (`backend/`) |
| Database | MySQL 8 |
| LLM | Groq, model `openai/gpt-oss-120b` (free tier) |

## How the agent works

```
Student (React) ──► POST /api/chat ──► Spring Boot: studentId taken from the JWT
                                          │
                     ┌──── AdvisorAgentService loop ────┐
                     │ Groq LLM decides the next step    │
                     │   ├─ GetTranscriptTool       ─┐   │
                     │   ├─ SearchCoursesTool        ├─► MySQL
                     │   └─ CheckTimetableClashTool ─┘   │
                     │ results go back to the LLM; repeat│
                     └───────────────┬───────────────────┘
                                     ▼
                   PlanVerifier (backend self-check of the final plan)
                     fails → sent back to the agent to fix
                     passes → answer + full trace returned to React
```

## The demo: missing prerequisite and timetable clash

Log in as **arun / demo123** (Arun Kumar, 22CS101) and click the first suggestion:

> Plan my subjects for next semester. I want Machine Learning, Web Technologies and Cloud Computing as electives.

The sample data has two problems built in, and the agent handles both by itself. The system
prompt gives it the goal and the rules (every core subject, at most 24 credits, no clashes,
the student's hours); the agent decides which tools to call and how to fix each problem.

| What the agent finds | Shown in the trace | How it fixes it (its own choice) |
|---|---|---|
| **CS511 Machine Learning needs MA301**, which Arun has not passed | Red "Problem found" from `SearchCoursesTool` | Leaves ML out, explains why, and picks another elective |
| **CS512 Web Technologies and CS513 Cloud Computing clash on Tue 10:00** | Red clash from `CheckTimetableClashTool` | Keeps one of them and replaces the other with an elective that fits |
| The final plan | Green "Self-check" from the backend | |

![UC1 demo: agent trace with both problems found and fixed](docs/uc1-demo.png)

Click **Show this timetable** on a plan check to see the week; a clash is red and a class
outside the student's hours is amber.

### Changing the plan (first review)

Ask these after the first plan, in the same chat:

| Ask | What happens |
|---|---|
| "I cannot come for classes after 1 PM. Please change my plan." | The backend reads the limit from the message, saves it, and the agent swaps every afternoon class (Cloud Computing Thu 2 PM, Mobile App Development Mon/Wed 2 PM, ...) for a morning elective. The self-check refuses any plan with a class ending after 1 PM. |
| "Remove Theory of Computation from my plan." | The agent removes it but must warn that it is a required core subject. The trace shows **Verified, 1 warning**, not "Fixed and verified". |
| Two other questions, then "Change the last plan: ..." | The last verified plan, the time limits and the dropped core subject are kept in `agent_memory`, so the agent starts from the right plan and does not bring Theory of Computation back. |

**Clear chat** also clears the saved plan and time limits.

Other suggestions to try:
- "Can I take Machine Learning next semester?" (the missing prerequisite only)
- "Show me the grades of student 22CS114." (refused: the agent can only read the logged-in student)
- Log in as **divya / demo123**: she has passed MA301, so Machine Learning is allowed.

The LLM is real, so the wording changes between runs. The tool results and the self-check
come from code and MySQL, so the problems found and the final plan's checks do not.

## Run it

You need Java 17 or newer (JDK), Node.js 20+, MySQL 8 and a free Groq API key from https://console.groq.com/keys.

**1. Create the database (once).** In the MySQL client as root:

```sql
CREATE DATABASE college_db;
CREATE USER 'advisor'@'localhost' IDENTIFIED BY 'choose-a-password';
GRANT ALL PRIVILEGES ON college_db.* TO 'advisor'@'localhost';
```

Tables and sample data are created automatically when the backend starts
(`backend/src/main/resources/schema.sql` and `data.sql`).

**2. Add your private settings (once).** In `backend/`, copy `application-local.properties.example`
to `application-local.properties` and fill in your MySQL user and password and your Groq key.
Git ignores this file, so your key never goes to GitHub. Never put the key in
`application.properties`, which is public.

**3. Start the backend** (from `backend/`):

```bash
./mvnw spring-boot:run          # Windows: .\mvnw.cmd spring-boot:run
```

Or, instead of the file, use environment variables. Use one or the other: if a setting is in the
file, the file's value is used. On macOS or Linux:

```bash
export GROQ_API_KEY=your-groq-key
export DB_PASSWORD=choose-a-password
./mvnw spring-boot:run
```

On Windows (PowerShell):

```powershell
$env:GROQ_API_KEY="your-groq-key"; $env:DB_PASSWORD="choose-a-password"; .\mvnw.cmd spring-boot:run
```

**4. Start the frontend** (from `frontend/`), then open http://localhost:5173:

```bash
npm install
npm run dev
```

**Put it online:** see [docs/DEPLOY.md](docs/DEPLOY.md) (TiDB Cloud database + Render backend + Vercel frontend, all free plans).

### Settings (environment variables)

| Variable | Default | Purpose |
|---|---|---|
| `GROQ_API_KEY` | (none, required) | Groq API key. Never put it in the code or in Git. |
| `GROQ_MODEL` | `openai/gpt-oss-120b` | Groq model with tool calling |
| `DB_URL` | `jdbc:mysql://localhost:3306/college_db` | MySQL connection |
| `DB_USER` / `DB_PASSWORD` | `advisor` / (empty) | MySQL login |
| `JWT_SECRET` | random per run | 32+ characters; set it so logins survive a restart |
| `DEMO_PASSWORD` | `demo123` | Password of the demo students |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Websites allowed to call the API (your Vercel address when deployed) |
| `PORT` | `8080` | Backend port (Render sets it) |

**Groq free tier:** about 8,000 tokens per minute and 100 requests per day for this model. One
question uses about 5,000 to 10,000 tokens and 3 to 6 requests, so if you ask twice in a row the
backend waits for Groq (up to 30 seconds at a time) and then carries on. Plan for about 20 demo
questions a day; when the daily quota is used up the chat says so and when to try again.

**Sleeping backend:** on Render's free plan the backend sleeps when idle and takes 2 to 4 minutes
to wake. The login page shows "The server is starting" until it answers, then "Server is ready".

## Tests

```bash
cd backend
./mvnw test                                                   # 34 tests, no Groq calls
GROQ_API_KEY=your-key ./mvnw test -Dgroups=live -DexcludedGroups=none   # 1 real Groq run
```

Regular tests use H2 (in MySQL mode) and a scripted fake LLM. They cover the three tools, the
agent loop finding and fixing both problems, the self-check rejecting a bad plan, each case from
the first review (a class after 1 PM, a core subject dropped without a warning, the saved plan
sent two questions later, a requested subject dropped without a reason), and the
guardrails (a student ID in the request body or in the LLM's tool arguments is ignored; forged
tokens are rejected).

## API (Phase 1)

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/auth/login` | `{username, password}` → JWT |
| POST | `/api/chat` | `{message}` → answer, agent trace, counters |
| GET | `/api/chat/history` | The student's saved messages (agent memory) |
| DELETE | `/api/chat/history` | Clear the chat (handy before a demo) |

## Folders

```
backend/   Spring Boot: agent/ (loop, prompt, self-check), agent/tools/, llm/ (Groq client),
           controller/, service/, repository/, entity/, dto/, security/
frontend/  React: pages/LoginPage, pages/student/ChatPage, components/AgentTrace, TimetableGrid
prototype/ The earlier clickable mock (no LLM)
docs/      Report material
```
