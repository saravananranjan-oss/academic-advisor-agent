package edu.college.advisor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.college.advisor.agent.AdvisorAgentService;
import edu.college.advisor.agent.PlanVerifier;
import edu.college.advisor.agent.tools.AgentTool;
import edu.college.advisor.dto.AgentStep;
import edu.college.advisor.dto.ChatResponse;
import edu.college.advisor.service.AcademicRecordService.Transcript;
import edu.college.advisor.service.ChatHistoryService;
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

    @BeforeEach
    void clearHistory() {
        history.clear("22CS101");
        history.clear("22CS114");
    }

    private AdvisorAgentService agent(ScriptedLlm llm) {
        return new AdvisorAgentService(llm, tools, history, mapper, verifier, 10, 2);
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
        assertThat(res.problemsFound()).isEqualTo(2);   // missing prerequisite + clash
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
        // Memory: the exchange is saved
        assertThat(history.all("22CS101")).hasSize(2);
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
                .anyMatch(p -> p.contains("Tue 10:00"))
                .anyMatch(p -> p.contains("not the plan you last checked"));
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
