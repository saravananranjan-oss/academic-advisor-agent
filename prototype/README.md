# UI prototype (sample data)

`index.html` is a clickable prototype of the AI Academic Advisor Agent. Open it in a
browser — no install or server needed.

- **Agent trace** shows each step: reason → tool call → observe → decision.
- **"Plan my semester 5 subjects"** shows the agent handling a **missing prerequisite**
  (CS511 needs MA301) and a **timetable clash** (CS512 and CS513 on Tue 10:00), then
  re-checking until the plan is valid.
- **Advisor** view: approve or reject plans the agent saved as PENDING (UC3).

The agent run is simulated in the browser with the same five tools as the design.
No Claude API call is made. The real app runs these tools through Claude in Spring Boot.

Live version: https://claude.ai/artifact/Ko3P5EMuML4yuE8k3EMhP6 (private until shared).
