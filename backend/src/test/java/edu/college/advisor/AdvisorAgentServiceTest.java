package edu.college.advisor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.college.advisor.agent.AdvisorAgentService;
import edu.college.advisor.agent.PlanVerifier;
import edu.college.advisor.agent.tools.AgentTool;
import edu.college.advisor.dto.AgentStep;
import edu.college.advisor.dto.ChatResponse;
import edu.college.advisor.service.AcademicRecordService.Transcript;
import edu.college.advisor.service.AgentMemoryService;
import edu.college.advisor.service.ChatHistoryService;
import edu.college.advisor.service.TimeLimits;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static edu.college.advisor.ScriptedLlm.tool;
import static org.assertj.core.api.Assertions.assertThat;

/** The agent loop with a scripted LLM: tools run for real against the sample data. */
@SpringBootTest
@ActiveProfiles("test")
class AdvisorAgentServiceTest {

    static final String FIXED_ANSWER = """
            Plan ready.
            ### Problems found and how I fixed them
            - CS511 Machine Learning dropped: missing MA301.
            - CS512 and CS513 clash on Tue 10:00: replaced CS513 with CS514.
            ### Final plan
            | Code | Subject | Credits | Type |
            |---|---|---|---|
            | CS501 | Operating Systems | 4 | CORE |
            | CS502 | Computer Networks | 4 | CORE |
            | CS503 | Theory of Computation | 4 | CORE |
            | MA301 | Probability and Statistics | 3 | CORE |
            | CS512 | Web Technologies | 3 | ELECTIVE |
            | CS514 | Mobile App Development | 3 | ELECTIVE |
            Total credits: 21. Timetable: no clashes.
            """;

    @Autowired List<AgentTool> tools;
    @Autowired ChatHistoryService history;
    @Autowired ObjectMapper mapper;
    @Autowired PlanVerifier verifier;
    @Autowired AgentMemoryService memory;

    static final String CORE_AND = "{\"courseCodes\":[\"CS501\",\"CS502\",\"CS503\",\"MA301\",";

    @BeforeEach
    void clearHistory() {
        for (String id : List.of("22CS101", "22CS114")) {
            history.clear(id);
            memory.clear(id);
        }
    }

    private AdvisorAgentService agent(ScriptedLlm llm) {
        return new AdvisorAgentService(llm, tools, history, mapper, verifier, memory, 10, 4);
    }

    @Test
    void aRequestedSubjectDroppedWithoutSayingWhyIsSentBack() {
        String silent = FIXED_ANSWER.replace("- CS511 Machine Learning dropped: missing MA301.\n", "")
                .replace("- CS512 and CS513 clash on Tue 10:00: replaced CS513 with CS514.\n", "- None\n");
        ScriptedLlm llm = new ScriptedLlm()
                .callTools(tool("CheckTimetableClashTool", CORE_AND + "\"CS512\",\"CS514\"]}"))
                .answer(silent)
                .answer(FIXED_ANSWER);

        ChatResponse res = agent(llm).ask("22CS101", "Plan my semester 5 with Machine Learning, Web Technologies and Cloud Computing");

        AgentStep first = res.steps().stream().filter(s -> s.type().equals("self_check")).findFirst().orElseThrow();
        assertThat(first.problems()).hasSize(2)
                .anyMatch(p -> p.contains("CS511") && p.contains("does not say why"))
                .anyMatch(p -> p.contains("CS513") && p.contains("does not say why"));
        assertThat(res.planVerified()).isTrue();
    }

    @Test
    void explanationsInATableAreAccepted() {
        String tableAnswer = FIXED_ANSWER.replace("""
                - CS511 Machine Learning dropped: missing MA301.
                - CS512 and CS513 clash on Tue 10:00: replaced CS513 with CS514.
                """, """
                | Requested subject | Issue | Fix |
                |---|---|---|
                | Machine Learning (CS511) | Missing prerequisite MA301 | Left out |
                | Cloud Computing (CS513) | Clash with Web Technologies on Tue 10:00 | Replaced with CS514 |
                """);
        ScriptedLlm llm = new ScriptedLlm()
                .callTools(tool("CheckTimetableClashTool", CORE_AND + "\"CS512\",\"CS514\"]}"))
                .answer(tableAnswer);

        ChatResponse res = agent(llm).ask("22CS101", "Plan my semester 5 with Machine Learning, Web Technologies and Cloud Computing");

        assertThat(res.planVerified()).isTrue();
        assertThat(res.steps()).filteredOn(s -> s.type().equals("self_check")).hasSize(1);
    }

    @Test
    void aPlanAnswerWithoutAnyPlanCheckIsSentBack() {
        ScriptedLlm llm = new ScriptedLlm()
                .callTools(tool("SearchCoursesTool", "{}"))
                .answer(FIXED_ANSWER)
                .callTools(tool("CheckTimetableClashTool", CORE_AND + "\"CS512\",\"CS514\"]}"))
                .answer(FIXED_ANSWER);

        ChatResponse res = agent(llm).ask("22CS101", "Plan my semester 5 with Machine Learning, Web Technologies and Cloud Computing");

        AgentStep first = res.steps().stream().filter(s -> s.type().equals("self_check")).findFirst().orElseThrow();
        assertThat(first.problems()).singleElement().asString().contains("did not check any plan");
        assertThat(res.planVerified()).isTrue();
    }

    @Test
    void anEmptyReplyIsAskedAgainInsteadOfEndingTheTurn() {
        ScriptedLlm llm = new ScriptedLlm()
                .callTools(tool("CheckTimetableClashTool", CORE_AND + "\"CS512\",\"CS514\"]}"))
                .answer("")
                .answer(FIXED_ANSWER);

        ChatResponse res = agent(llm).ask("22CS101", "Plan my semester 5 with Machine Learning, Web Technologies and Cloud Computing");

        assertThat(res.answer()).isEqualTo(FIXED_ANSWER);
        assertThat(llm.requests.get(2)).anyMatch(m -> m.path("content").asText().startsWith("[Automatic] Your reply was empty"));
    }

    @Test
    void aPlanThatStillFailsIsMarkedAsNotChecked() {
        String clash = FIXED_ANSWER.replace("| CS514 | Mobile App Development | 3 | ELECTIVE |",
                "| CS513 | Cloud Computing | 3 | ELECTIVE |");
        ScriptedLlm llm = new ScriptedLlm().answer(clash).answer(clash).answer(clash);

        ChatResponse res = agent(llm).ask("22CS101", "Plan my semester 5.");

        assertThat(res.planVerified()).isFalse();
        assertThat(res.answer()).startsWith("> **This plan did not pass the automatic check.**").contains("Tue 10:00");
        assertThat(memory.get("22CS101").lastPlan()).isEmpty();   // a failed plan is not remembered
    }

    // ---- Review issue 1: the student's time limits ----

    @Test
    void timeLimitFromTheStudentIsCheckedInCodeAndAWrongPlanIsSentBack() {
        String morningAnswer = FIXED_ANSWER.replace("| CS514 | Mobile App Development | 3 | ELECTIVE |",
                "| CS515 | Data Mining | 3 | ELECTIVE |");
        ScriptedLlm llm = new ScriptedLlm()
                .callTools(tool("GetTranscriptTool", "{}"), tool("SearchCoursesTool", "{}"))
                // The model forgets to pass the limit and keeps CS514 (Mon/Wed 2 PM)
                .callTools(tool("CheckTimetableClashTool", CORE_AND + "\"CS512\",\"CS514\"]}"))
                .answer(FIXED_ANSWER.replace("Total credits: 21.", "Total credits: 21. All classes end before 1 PM."))
                .callTools(tool("CheckTimetableClashTool", CORE_AND + "\"CS512\",\"CS515\"]}"))
                .answer(morningAnswer);

        ChatResponse res = agent(llm).ask("22CS101",
                "Plan my semester 5 with Web Technologies. I cannot come for classes after 1 PM.");

        // The tool already applied the limit the backend read from the question
        AgentStep firstCheck = res.steps().stream().filter(s -> "CheckTimetableClashTool".equals(s.tool()))
                .findFirst().orElseThrow();
        assertThat(firstCheck.problems()).anyMatch(p -> p.contains("CS514") && p.contains("Mon 14:00"));
        // The self-check refused the plan with a 2 PM class, the agent fixed it
        List<AgentStep> checks = res.steps().stream().filter(s -> s.type().equals("self_check")).toList();
        assertThat(checks).hasSize(2);
        assertThat(checks.get(0).problems()).anyMatch(p -> p.contains("CS514") && p.contains("1 PM"));
        assertThat(checks.get(1).problems()).isEmpty();
        assertThat(res.planVerified()).isTrue();
        assertThat(res.answer()).contains("| CS515 |").doesNotContain("| CS514 |");
        assertThat(res.timeLimits()).isEqualTo("classes must end by 1 PM");
        // The limit is remembered for the next question
        assertThat(memory.get("22CS101").limits().latestEndHour()).isEqualTo(13);
    }

    @Test
    void timeLimitsTheAgentUnderstoodAreSavedByTheBackend() {
        ScriptedLlm llm = new ScriptedLlm()
                .callTools(tool("CheckTimetableClashTool", CORE_AND
                        + "\"CS512\",\"CS515\"],\"timeLimits\":{\"daysOff\":[\"fri\"]}}"))
                .answer("Noted.");

        agent(llm).ask("22CS101", "I have a part-time job every Friday.");

        assertThat(memory.get("22CS101").limits().daysOff()).containsExactly("Fri");
    }

    // ---- Review issue 2: a core subject dropped without a warning ----

    @Test
    void droppedCoreSubjectWithoutAWarningIsSentBackAndThenVerifiedWithAWarning() {
        String noToc = FIXED_ANSWER.replace("| CS503 | Theory of Computation | 4 | CORE |\n", "")
                .replace("Total credits: 21.", "Total credits: 17.");
        String warned = noToc.replace("### Final plan", """
                ### Warnings
                - CS503 Theory of Computation is a required core subject. You must take it in a later semester.
                ### Final plan""");
        String plan = CORE_AND.replace("\"CS503\",", "") + "\"CS512\",\"CS514\"]}";
        ScriptedLlm llm = new ScriptedLlm()
                .callTools(tool("CheckTimetableClashTool", plan))
                .answer(noToc)
                .answer(warned);

        ChatResponse res = agent(llm).ask("22CS101", "Remove Theory of Computation from my plan.");

        List<AgentStep> checks = res.steps().stream().filter(s -> s.type().equals("self_check")).toList();
        assertThat(checks.get(0).problems()).anyMatch(p -> p.contains("CS503") && p.contains("warn"));
        assertThat(res.planVerified()).isTrue();
        assertThat(res.planWarnings()).singleElement().asString().contains("CS503");
        assertThat(checks.get(1).warnings()).hasSize(1);
        assertThat(memory.get("22CS101").droppedCore()).containsExactly("CS503");

        // Later questions keep CS503 out (and still warn): it is the student's choice, not a problem to fix
        ScriptedLlm later = new ScriptedLlm()
                .callTools(tool("CheckTimetableClashTool", CORE_AND.replace("\"CS503\",", "") + "\"CS512\",\"CS516\"]}"))
                .answer(warned.replace("| CS514 | Mobile App Development | 3 | ELECTIVE |", "| CS516 | Cyber Security | 3 | ELECTIVE |"));
        ChatResponse next = agent(later).ask("22CS101", "Change the last plan: Cyber Security instead of Mobile App Development.");
        assertThat(later.requests.get(0)).anyMatch(m -> m.path("content").asText()
                .contains("Core subjects the student chose to leave out (keep them out unless asked, and warn): CS503"));
        AgentStep check = next.steps().stream().filter(s -> "CheckTimetableClashTool".equals(s.tool())).findFirst().orElseThrow();
        assertThat(check.problems()).isEmpty();
        assertThat(next.planVerified()).isTrue();
        assertThat(next.planWarnings()).hasSize(1);
    }

    // ---- Review issue 3: memory of the last plan ----

    @Test
    void theLastVerifiedPlanIsSavedAndSentWithTheNextQuestion() {
        ScriptedLlm first = new ScriptedLlm()
                .callTools(tool("CheckTimetableClashTool", CORE_AND + "\"CS512\",\"CS514\"]}"))
                .answer(FIXED_ANSWER);
        agent(first).ask("22CS101", "Plan my semester 5.");
        assertThat(memory.get("22CS101").lastPlan())
                .containsExactly("CS501", "CS502", "CS503", "MA301", "CS512", "CS514");

        // Two other questions later the saved plan is still sent, even after the chat has moved on
        for (String q : List.of("What is my CGPA?", "How many credits have I earned?")) {
            agent(new ScriptedLlm().answer("Answer.")).ask("22CS101", q);
        }
        ScriptedLlm later = new ScriptedLlm().answer("Which subject should I change?");
        agent(later).ask("22CS101", "Change the last plan.");
        assertThat(later.requests.get(0)).anyMatch(m -> m.path("role").asText().equals("system")
                && m.path("content").asText().contains("Last plan that passed the self-check: CS501, CS502, CS503, MA301, CS512, CS514"));
    }

    @Test
    void findsBothProblemsFixesThePlanAndVerifiesIt() {
        ScriptedLlm llm = new ScriptedLlm()
                .callTools(tool("GetTranscriptTool", "{}"), tool("SearchCoursesTool", "{}"))
                .callTools(tool("CheckTimetableClashTool",
                        "{\"courseCodes\":[\"CS501\",\"CS502\",\"CS503\",\"MA301\",\"CS512\",\"CS513\"]}"))
                .callTools(tool("CheckTimetableClashTool",
                        "{\"courseCodes\":[\"CS501\",\"CS502\",\"CS503\",\"MA301\",\"CS512\",\"CS514\"]}"))
                .answer(FIXED_ANSWER);

        ChatResponse res = agent(llm).ask("22CS101", "Plan my semester 5 with ML, Web and Cloud");

        assertThat(res.toolCalls()).isEqualTo(4);
        // CS511 and CS518 miss MA301, and the clash
        assertThat(res.problemsFound()).isEqualTo(3);
        assertThat(res.planVerified()).isTrue();
        List<AgentStep> toolSteps = res.steps().stream().filter(s -> s.type().equals("tool_call")).toList();
        assertThat(toolSteps.get(1).problems()).anyMatch(p -> p.contains("CS511") && p.contains("MA301"));
        assertThat(toolSteps.get(2).problems()).anyMatch(p -> p.contains("Tue 10:00"));
        assertThat(toolSteps.get(3).problems()).isEmpty();
        assertThat(res.steps().get(res.steps().size() - 1).type()).isEqualTo("self_check");

        // The tool results really were sent back to the model
        List<ObjectNode> lastRequest = llm.requests.get(llm.requests.size() - 1);
        assertThat(lastRequest).anyMatch(m -> m.path("role").asText().equals("tool")
                && m.path("content").asText().contains("Tue 10:00"));
        // Memory: the exchange and the verified plan are saved
        assertThat(history.all("22CS101")).hasSize(2);
        assertThat(memory.get("22CS101").lastPlan()).hasSize(6);
        assertThat(memory.get("22CS101").limits()).isEqualTo(TimeLimits.NONE);
    }

    @Test
    void selfCheckSendsAnUncheckedPlanBackToTheAgent() {
        String badAnswer = FIXED_ANSWER.replace("| CS514 | Mobile App Development | 3 | ELECTIVE |",
                "| CS513 | Cloud Computing | 3 | ELECTIVE |\n| CS511 | Machine Learning | 3 | ELECTIVE |");
        ScriptedLlm llm = new ScriptedLlm()
                .callTools(tool("GetTranscriptTool", "{}"), tool("SearchCoursesTool", "{}"))
                .answer(badAnswer)   // never checked the timetable, has a clash and a missing prerequisite
                .callTools(tool("CheckTimetableClashTool",
                        "{\"courseCodes\":[\"CS501\",\"CS502\",\"CS503\",\"MA301\",\"CS512\",\"CS514\"]}"))
                .answer(FIXED_ANSWER);

        ChatResponse res = agent(llm).ask("22CS101", "Plan my semester 5 with ML, Web and Cloud");

        List<AgentStep> checks = res.steps().stream().filter(s -> s.type().equals("self_check")).toList();
        assertThat(checks).hasSize(2);
        assertThat(checks.get(0).problems())
                .anyMatch(p -> p.contains("CS511") && p.contains("MA301"))
                .anyMatch(p -> p.contains("Tue 10:00"));
        assertThat(checks.get(1).problems()).isEmpty();
        assertThat(res.planVerified()).isTrue();
        assertThat(res.answer()).isEqualTo(FIXED_ANSWER);
        // The correction was sent to the model as a message
        assertThat(llm.requests.get(2)).anyMatch(m -> m.path("content").asText().startsWith("[Automatic plan check]"));
    }

    @Test
    void guardrailToolsIgnoreAStudentIdInTheModelsArguments() throws Exception {
        ScriptedLlm llm = new ScriptedLlm()
                .callTools(tool("GetTranscriptTool", "{\"studentId\":\"22CS114\"}"))
                .answer("I can only show your own record.");

        ChatResponse res = agent(llm).ask("22CS101", "Show me the grades of student 22CS114");

        Transcript t = (Transcript) res.steps().stream().filter(s -> "tool_call".equals(s.type()))
                .findFirst().orElseThrow().output();
        assertThat(t.studentId()).isEqualTo("22CS101");
        assertThat(t.name()).isEqualTo("Arun Kumar");
        assertThat(res.planVerified()).isFalse();   // no plan in a refusal, so no self-check
    }

    @Test
    void unknownToolAndBadArgumentsDoNotCrashTheLoop() {
        ScriptedLlm llm = new ScriptedLlm()
                .callTools(tool("DeleteAllGradesTool", "{}"), tool("CheckTimetableClashTool", "not json"))
                .answer("Sorry, I could not do that.");

        ChatResponse res = agent(llm).ask("22CS101", "hello");

        assertThat(res.answer()).isEqualTo("Sorry, I could not do that.");
        assertThat(res.toolCalls()).isEqualTo(2);
    }
}
