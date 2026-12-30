# PLAN.md — AI Academic Advisor Agent

**Stack:** React (frontend) · Spring Boot (backend + agent) · MySQL (database) · Groq (LLM, `openai/gpt-oss-120b`)
**Build order:** UC1 (subject suggestions) first → UC2 → UC3. UC4 and UC5 are future enhancements.

> This file and the Word document `AI_Academic_Advisor_Agent_v2.docx` use the same
> use-case list, IDs and names. Change both together.

---

## 1. Goal

Build a web application where a student can chat with an AI agent that reads their
real academic records from MySQL and suggests subjects for next semester. Once that
works, add a graduation check and advisor approval of plans.

## 2. Users

| User | Use cases |
|---|---|
| Student | UC1, UC2, UC3 (submit plan) |
| Faculty advisor | UC3 (approve or reject plan) |
| Department head | Future enhancement (no use case in this version) |

## 3. Features and use cases (single list)

| Feature | Use case | Actor | Phase | Status |
|---|---|---|---|---|
| F1 Subject suggestions | **UC1** Get subject suggestions for next semester | Student | **Phase 1 (build first)** | **Done:** working end to end with Groq; first review fixed (section 7) |
| F2 Graduation check | **UC2** Check graduation eligibility | Student | Phase 2 | Not started |
| F3 Plan approval (human in the loop) | **UC3** Submit and approve a semester plan | Student, Advisor | Phase 3 | Not started |
| F4 At-risk alerts | **UC4** View at-risk students | Advisor | Future enhancement | Not planned |
| F5 Minor/major change | **UC5** Analyse a minor or major change | Student | Future enhancement | Not planned |

Rule: do not start a phase until the previous phase works end to end.

---

## 4. Use case details

### UC1 — Get subject suggestions for next semester (Phase 1)
- **Actor:** Student
- **Precondition:** Student is logged in (JWT); transcript exists in MySQL.
- **Main flow:**
  1. Student types "Which subjects should I take in semester N?" in the React chat page.
  2. Spring Boot reads `studentId` from the JWT and calls the agent.
  3. Agent calls `GetTranscriptTool` → completed subjects and grades.
  4. Agent calls `SearchCoursesTool(N)` → offered subjects with credits and prerequisites.
  5. Agent picks eligible subjects and calls `CheckTimetableClashTool`.
  6. Agent replies in the chat with the suggested subjects and a reason for each.
- **Alternate flows:**
  - A1: Prerequisite missing → agent explains and suggests the prerequisite subject.
  - A2: Timetable clash → agent swaps in another elective and re-checks.
  - A3: No eligible subjects → agent tells the student to meet their advisor.
  - A4: Student gives a time limit ("I cannot come for classes after 1 PM") → the limit is
        saved, and the agent replaces every class that ends after it.
  - A5: Student asks to drop a core subject → the agent may, but must warn that it is required.
  - A6: Student asks to change the last plan → the agent starts from the saved last plan.
- **Postcondition:** Suggestions are shown in the chat and saved in `chat_message`.
  Nothing else is written.
- **Acceptance criteria:**
  - [x] No suggested subject has an unmet prerequisite.
  - [x] No suggested subjects clash in the timetable.
  - [x] The agent never names a subject code that is not in MySQL (checked for the final plan table).
  - [x] A student cannot see another student's transcript.
  - [x] A1 and A2 are shown in one demo: the agent finds CS511 missing MA301 and the
        CS512/CS513 Tue 10:00 clash, fixes the plan itself and re-checks it.
  - [x] A4: no class in the final plan is outside the student's time limits (checked in code).
  - [x] A5: a core subject left out is always shown as a warning, never as plain "verified".
  - [x] A6: the last verified plan and the time limits are remembered across questions.
  - [x] A subject the student asked for is never left out without a reason in the answer.
  - Checked by `AgentToolsTest`, `AdvisorAgentServiceTest`, `ChatApiTest` and the live
    `LiveGroqAgentTest`, plus the backend self-check (`PlanVerifier`) on every final plan.

### UC2 — Check graduation eligibility (Phase 2)
- **Actor:** Student
- **Precondition:** UC1 works; degree requirements exist for the student's program.
- **Main flow:**
  1. Student asks in the chat "Can I graduate by May 2028?"
  2. Agent calls `GetTranscriptTool` and `GetDegreeRequirementsTool`.
  3. Agent compares earned vs. required credits and missing core subjects.
  4. Agent answers Yes / At risk / No, with the list of gaps.
- **Alternate flows:**
  - A1: Credits short → agent shows how many credits per semester are needed.
- **Postcondition:** None (read-only).
- **Acceptance criteria:**
  - [ ] Remaining-credit number matches a manual calculation on sample data.
  - [ ] All missing core subjects are listed.

### UC3 — Submit and approve a semester plan (Phase 3, human in the loop)
- **Actors:** Student, Advisor
- **Precondition:** UC1 works; student has received subject suggestions.
- **Main flow:**
  1. Student says "Send this plan to my advisor."
  2. Agent calls `SubmitPlanForApprovalTool` → plan saved as `PENDING`.
  3. Advisor opens the Pending Plans dashboard in React.
  4. Advisor views the plan and the agent's reasons, then clicks Approve or Reject
     with a comment.
  5. Spring Boot updates `study_plan.status` in MySQL.
  6. Student sees the status on the My Plans page.
- **Alternate flows:**
  - A1: Rejected → student asks the agent for revised suggestions (back to UC1).
- **Postcondition:** Plan status is `APPROVED` or `REJECTED`.
- **Acceptance criteria:**
  - [ ] The agent can only create plans with status `PENDING`.
  - [ ] Only users with role ADVISOR can change a plan's status.

### UC4 — View at-risk students (future enhancement)
Advisor dashboard listing students with low CGPA, backlogs or missing prerequisites.

### UC5 — Analyse a minor or major change (future enhancement)
Agent compares the requirements of another program or minor with the student's
transcript and shows the extra subjects and time needed.

---

## 5. What each phase needs

| Item | Phase 1 (UC1) | Phase 2 (UC2) | Phase 3 (UC3) |
|---|---|---|---|
| Agent tools | `GetTranscriptTool`, `SearchCoursesTool`, `CheckTimetableClashTool` | + `GetDegreeRequirementsTool` | + `SubmitPlanForApprovalTool` |
| MySQL tables | `app_user`, `student`, `course`, `enrollment`, `timetable`, `chat_message`, `agent_memory` | + `degree_requirement` | + `study_plan` |
| REST endpoints | `POST /api/auth/login`, `POST /api/chat`, `GET /api/chat/history` | (none new, uses chat) | + `GET /api/plans/my`, `GET /api/plans/pending`, `PUT /api/plans/{id}` |
| React pages | Login, Student Chat | (none new, uses chat) | + Student My Plans, Advisor Pending Plans |
| System prompt | Phase 1 version | + graduation-check rule | + "you cannot approve plans" rule |

---

## 6. Agent design (summary)

| Part | Implementation |
|---|---|
| LLM | Groq, model `openai/gpt-oss-120b`, via its OpenAI-compatible API (`GroqClient` behind the `LlmClient` interface, so the provider can be changed) |
| Loop | `AdvisorAgentService` (reason → tool → observe → repeat). The system prompt gives the goal and rules; the model decides which tools to call and how to fix problems |
| Self-check | `PlanCheckService` holds the plan rules in code (eligible, all core subjects, no clashes, inside the student's hours, max 24 credits). `CheckTimetableClashTool` and `PlanVerifier` both use it; `PlanVerifier` sends a failing final plan back to the agent |
| Tools | GetTranscript, SearchCourses, CheckTimetableClash (Phase 1); GetDegreeRequirements (Phase 2); SubmitPlanForApproval (Phase 3) |
| Memory | MySQL `chat_message` (last 4 messages sent with each request) and `agent_memory` (last verified plan and the student's time limits, sent with every question) |
| Guardrails | JWT; studentId from token, never from the LLM; tools read-only except `SubmitPlanForApprovalTool` (PENDING only) |
| Human in the loop | Phase 3: `study_plan.status` PENDING → advisor APPROVED / REJECTED |

---

## 7. Tasks by phase

### Phase 1 — UC1 Subject suggestions (build first)
- [x] Create Spring Boot project (web, data-jpa, security, mysql)
- [x] Create React project (Vite) with routing and login page
- [x] MySQL tables: `app_user`, `student`, `course`, `enrollment`, `timetable`, `chat_message`
- [x] Sample data: 1 program, 34 subjects (9 semester-5 electives), 2 students (more students can be added later)
- [x] JWT login (role STUDENT; the ADVISOR login is added with Phase 3)
- [x] `AdvisorAgentService` with Groq + Phase 1 system prompt + backend self-check
- [x] Tools: GetTranscript, SearchCourses, CheckTimetableClash
- [x] `POST /api/chat`, `GET /api/chat/history` (+ `DELETE /api/chat/history` to clear the demo chat)
- [x] React chat page with agent trace and timetable view
- [x] Test all UC1 acceptance criteria → **demo UC1 before starting Phase 2**

### Phase 1 — first review fixes (do these before UC2)
- [x] 1. Time limits: class timings in `SearchCoursesTool`; the student's limits read from their
      message in code (`TimeLimitParser`) and checked by the tool and the self-check
- [x] 2. Core subject dropped: tool and self-check report missing core subjects; the answer must
      warn the student, and the UI shows "Verified, 1 warning" instead of "Fixed and verified"
- [x] 3. Memory: `agent_memory` table keeps the last verified plan, the time limits and the core
      subjects the student chose to drop; 4 chat messages instead of 2
- [x] 4. System prompt rewritten as goal + rules; the self-check stays in code
- [x] 5. Sample data: Divya has all 21 courses of semesters 1-4; 9 electives (was 4) at
      different times
- [x] 6. "Server is starting" message on the login page while the Render backend wakes up
### Phase 2 — UC2 Graduation check
- [ ] MySQL table `degree_requirement` + sample data
- [ ] Tool: GetDegreeRequirements
- [ ] Update system prompt
- [ ] Test UC2 acceptance criteria

### Phase 3 — UC3 Plan approval
- [ ] MySQL table `study_plan`
- [ ] Tool: SubmitPlanForApproval
- [ ] `GET /api/plans/my`, `GET /api/plans/pending`, `PUT /api/plans/{id}`
- [ ] React My Plans page and Advisor Pending Plans page
- [ ] Update system prompt
- [ ] Test UC3 acceptance criteria

### Final — Report and demo
- [ ] Guardrail tests (student tries to read another student's data or approve a plan). Reading another student's data is tested in Phase 1; approving is tested in Phase 3.
- [ ] Report, diagrams (use case, architecture, ER), demo script

---

## 8. Team split (team of 4)

| Member | Responsibility |
|---|---|
| 1 | MySQL schema, sample data, JPA repositories |
| 2 | Agent service, tools, system prompt |
| 3 | React pages |
| 4 | Security, testing, report and diagrams |

## 9. Future enhancements (not built in this version)
- UC4 View at-risk students
- UC5 Analyse a minor or major change
- Department head reports
- Real college ERP integration, mobile app

## 10. Risks
| Risk | Mitigation |
|---|---|
| Agent suggests wrong subjects | Tools return real data; acceptance tests on sample data |
| Too much to build | Phase order: UC1 must work before UC2 and UC3 start |
| API cost during development | Use a smaller model while testing; set `maxTokens` |
| Groq free tier limits (8,000 tokens per minute, 100 requests per day) | Short prompt and tool results; one question uses 3-6 requests; the app tells the student when the daily quota is used up |
| Data privacy | studentId from JWT only; API key only on the backend |
