package edu.college.advisor;

import edu.college.advisor.agent.AdvisorAgentService;
import edu.college.advisor.dto.AgentStep;
import edu.college.advisor.dto.ChatResponse;
import edu.college.advisor.service.ChatHistoryService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Calls the real Groq API (uses free-tier tokens). Skipped by a normal "mvn test".
 * Run with: GROQ_API_KEY=... mvn test -Dgroups=live -DexcludedGroups=none
 */
@Tag("live")
@EnabledIfEnvironmentVariable(named = "GROQ_API_KEY", matches = ".+")
@SpringBootTest
@ActiveProfiles("test")
class LiveGroqAgentTest {

    @Autowired AdvisorAgentService agent;
    @Autowired ChatHistoryService history;

    @Test
    void agentFindsMissingPrerequisiteAndClashThenFixesThePlan() {
        history.clear("22CS101");
        ChatResponse res = agent.ask("22CS101",
                "Plan my subjects for next semester. I want Machine Learning, Web Technologies and Cloud Computing as electives.");

        assertThat(res.steps()).filteredOn(s -> "SearchCoursesTool".equals(s.tool()))
                .anyMatch(s -> s.problems().stream().anyMatch(p -> p.contains("CS511") && p.contains("MA301")));
        assertThat(res.steps()).filteredOn(s -> "CheckTimetableClashTool".equals(s.tool()))
                .anyMatch(s -> s.problems().stream().anyMatch(p -> p.contains("Tue 10:00")));
        AgentStep lastCheck = res.steps().stream().filter(s -> "self_check".equals(s.type()))
                .reduce((a, b) -> b).orElseThrow();
        assertThat(lastCheck.problems()).isEmpty();
        assertThat(res.planVerified()).isTrue();
        assertThat(res.answer()).contains("MA301");
    }
}
