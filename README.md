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

> Plan my semester 5 subjects. I want Machine Learning, Web Technologies and Cloud Computing as electives.

The sample data has two problems built in, and the agent handles both by itself:

| Step | What the agent does | Shown in the trace |
|---|---|---|
| 1 | Calls `GetTranscriptTool` and `SearchCoursesTool` | Arun has **not** passed MA301 |
| 2 | Sees **CS511 Machine Learning needs MA301** | Red "Problem found" |
| 3 | Drops Machine Learning; keeps MA301 (a semester 5 core) so ML can be taken later | Reason step |
| 4 | Calls `CheckTimetableClashTool` with Web + Cloud | Red: **CS512 and CS513 clash on Tue 10:00** |
| 5 | Keeps Web Technologies (listed first), swaps Cloud Computing for **CS514 Mobile App Development** | Reason step |
| 6 | Calls `CheckTimetableClashTool` again | Green: no clashes |
| 7 | Backend self-check passes | Green "Self-check" |

![UC1 demo: agent trace with both problems found and fixed](docs/uc1-demo.png)

The final plan has CS501, CS502, CS503, MA301, CS512 and CS514: 21 credits, no clashes.
Click **Show this timetable** on the first clash check to see the red Tuesday 10:00 cell.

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

**Groq free tier:** about 8,000 tokens per minute. One plan uses about 6,000 to 9,000 tokens, so
if you ask twice in a row the backend waits for Groq (up to 30 seconds) and then carries on.

## Tests

```bash
cd backend
./mvnw test                                                   # 16 tests, no Groq calls
GROQ_API_KEY=your-key ./mvnw test -Dgroups=live -DexcludedGroups=none   # 1 real Groq run
```

Regular tests use H2 (in MySQL mode) and a scripted fake LLM. They cover the three tools, the
agent loop finding and fixing both problems, the self-check rejecting a bad plan, and the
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
