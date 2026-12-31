package edu.college.advisor;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.college.advisor.agent.tools.AgentTool.ToolResult;
import edu.college.advisor.agent.tools.CheckTimetableClashTool;
import edu.college.advisor.agent.tools.GetTranscriptTool;
import edu.college.advisor.agent.tools.SearchCoursesTool;
import edu.college.advisor.service.AcademicRecordService.CourseOffering;
import edu.college.advisor.service.AcademicRecordService.Transcript;
import edu.college.advisor.service.AgentMemoryService;
import edu.college.advisor.service.PlanCheckService.PlanCheck;
import edu.college.advisor.service.TimeLimits;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The three Phase 1 tools against the sample data (H2 in MySQL mode). */
@SpringBootTest
@ActiveProfiles("test")
class AgentToolsTest {

    @Autowired GetTranscriptTool transcriptTool;
    @Autowired SearchCoursesTool searchTool;
    @Autowired CheckTimetableClashTool clashTool;
    @Autowired ObjectMapper mapper;
    @Autowired AgentMemoryService memory;

    @BeforeEach
    void forget() {
        memory.clear("22CS101");
        memory.clear("22CS114");
    }

    @Test
    void transcriptShowsArunHasNotPassedMa301() throws Exception {
        Transcript t = (Transcript) transcriptTool.run("22CS101", mapper.readTree("{}")).data();
        assertThat(t.name()).isEqualTo("Arun Kumar");
        assertThat(t.semestersCompleted()).isEqualTo(4);
        assertThat(t.nextSemester()).isEqualTo(5);
        assertThat(t.passedCourses()).hasSize(21).contains("CS103:A+").noneMatch(c -> c.startsWith("MA301"));
        assertThat(t.creditsEarned()).isEqualTo(69);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchFlagsMachineLearningMissingMa301() throws Exception {
        ToolResult r = searchTool.run("22CS101", mapper.readTree("{}"));   // no semester = next semester
        Map<String, Object> data = (Map<String, Object>) r.data();
        assertThat(data.get("semester")).isEqualTo(5);
        List<CourseOffering> courses = (List<CourseOffering>) data.get("courses");
        CourseOffering ml = courses.stream().filter(c -> c.code().equals("CS511")).findFirst().orElseThrow();
        assertThat(ml.status()).isEqualTo("missing prerequisite");
        assertThat(ml.missingPrerequisites()).containsExactly("MA301");
        // CS518 Natural Language Processing also needs MA301; everything else is open to Arun
        assertThat(courses).filteredOn(c -> !List.of("CS511", "CS518").contains(c.code()))
                .allMatch(c -> c.status().equals("eligible"));
        assertThat(r.problems()).containsExactly("Missing prerequisite: CS511 Machine Learning needs MA301",
                "Missing prerequisite: CS518 Natural Language Processing needs MA301");
        // Class timings are given to the agent before it plans
        assertThat(courses).filteredOn(c -> c.code().equals("CS514")).first()
                .satisfies(c -> assertThat(c.slots()).containsExactly("Mon 14:00", "Wed 14:00"));
        assertThat(courses).filteredOn(c -> c.type().equals("ELECTIVE")).hasSize(9);
    }

    @Test
    void divyaHasEveryCoreCourseOfSemesters1To4() throws Exception {
        Transcript t = (Transcript) transcriptTool.run("22CS114", mapper.readTree("{}")).data();
        assertThat(t.semestersCompleted()).isEqualTo(4);
        assertThat(t.passedCourses()).hasSize(22)
                .anyMatch(c -> c.startsWith("CS301:")).anyMatch(c -> c.startsWith("HS201:"))
                .anyMatch(c -> c.startsWith("MA301:"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchForDivyaHasNoMissingPrerequisite() throws Exception {
        ToolResult r = searchTool.run("22CS114", mapper.readTree("{\"semester\": 5}"));
        List<CourseOffering> courses = (List<CourseOffering>) ((Map<String, Object>) r.data()).get("courses");
        assertThat(courses).filteredOn(c -> c.code().equals("CS511")).allMatch(c -> c.status().equals("eligible"));
        assertThat(courses).filteredOn(c -> c.code().equals("MA301")).allMatch(c -> c.status().equals("already passed"));
        assertThat(r.problems()).isEmpty();
    }

    @Test
    void clashToolFindsWebAndCloudOnTuesday10() throws Exception {
        ToolResult r = clashTool.run("22CS101", mapper.readTree(
                "{\"courseCodes\": [\"CS501\",\"CS502\",\"CS503\",\"MA301\",\"CS512\",\"CS513\"]}"));
        PlanCheck report = (PlanCheck) r.data();
        assertThat(report.noClashes()).isFalse();
        assertThat(report.ok()).isFalse();
        assertThat(report.clashes()).hasSize(1);
        assertThat(report.clashes().get(0).slot()).isEqualTo("Tue 10:00");
        assertThat(report.clashes().get(0).courses()).containsExactly("CS512 Web Technologies", "CS513 Cloud Computing");
        assertThat(r.problems()).hasSize(1);
    }

    @Test
    void clashToolPassesTheFixedPlan() throws Exception {
        PlanCheck report = (PlanCheck) clashTool.run("22CS101", mapper.readTree(
                "{\"courseCodes\": [\"CS501\",\"CS502\",\"CS503\",\"MA301\",\"cs512\",\"CS514\"]}")).data();
        assertThat(report.noClashes()).isTrue();
        assertThat(report.ok()).isTrue();
        assertThat(report.totalCredits()).isEqualTo(21);
        assertThat(report.courses()).hasSize(6);
    }

    @Test
    void clashToolReportsUnknownCourses() throws Exception {
        PlanCheck report = (PlanCheck) clashTool.run("22CS101", mapper.readTree(
                "{\"courseCodes\": [\"CS501\",\"XX999\"]}")).data();
        assertThat(report.unknownCourses()).containsExactly("XX999");
        assertThat(report.ok()).isFalse();
    }

    @Test
    void clashToolFlagsClassesOutsideTheStudentsHours() throws Exception {
        ToolResult r = clashTool.run("22CS101", mapper.readTree("{\"courseCodes\": [\"CS501\",\"CS502\","
                + "\"CS503\",\"MA301\",\"CS512\",\"CS514\"], \"timeLimits\": {\"latestEndHour\": 13}}"));
        PlanCheck report = (PlanCheck) r.data();
        assertThat(report.ok()).isFalse();
        assertThat(report.outsideTimeLimits()).hasSize(2)
                .allMatch(t -> t.course().equals("CS514 Mobile App Development"));
        assertThat(r.problems()).anyMatch(p -> p.contains("Mon 14:00") && p.contains("1 PM"));
    }

    @Test
    void clashToolAppliesSavedTimeLimitsEvenWhenTheAgentLeavesThemOut() throws Exception {
        memory.saveLimits("22CS101", new TimeLimits(13, null, List.of()));
        PlanCheck report = (PlanCheck) clashTool.run("22CS101", mapper.readTree(
                "{\"courseCodes\": [\"CS501\",\"CS502\",\"CS503\",\"MA301\",\"CS512\",\"CS513\"]}")).data();
        assertThat(report.outsideTimeLimits()).anyMatch(t -> t.slot().equals("Thu 14:00"));
        PlanCheck morning = (PlanCheck) clashTool.run("22CS101", mapper.readTree(
                "{\"courseCodes\": [\"CS501\",\"CS502\",\"CS503\",\"MA301\",\"CS512\",\"CS515\"]}")).data();
        assertThat(morning.ok()).isTrue();
    }

    @Test
    void aCoreSubjectTheStudentAskedToDropIsAllowedButNotAProblem() throws Exception {
        ToolResult r = clashTool.run(new edu.college.advisor.agent.tools.AgentTool.Context("22CS101",
                "Remove Theory of Computation from my plan.", TimeLimits.NONE, List.of()), mapper.readTree(
                "{\"courseCodes\": [\"CS501\",\"CS502\",\"MA301\",\"CS512\",\"CS514\"]}"));
        PlanCheck report = (PlanCheck) r.data();
        assertThat(report.missingCore()).isEmpty();
        assertThat(report.coreDroppedByStudent()).extracting(c -> c.code()).containsExactly("CS503");
        assertThat(report.ok()).isTrue();
        assertThat(r.problems()).isEmpty();
    }

    @Test
    void clashToolReportsACoreSubjectLeftOut() throws Exception {
        ToolResult r = clashTool.run("22CS101", mapper.readTree(
                "{\"courseCodes\": [\"CS501\",\"CS502\",\"MA301\",\"CS512\",\"CS514\"]}"));
        PlanCheck report = (PlanCheck) r.data();
        assertThat(report.ok()).isFalse();
        assertThat(report.missingCore()).extracting(c -> c.code()).containsExactly("CS503");
        assertThat(r.problems()).containsExactly("Core subject left out: CS503 Theory of Computation.");
    }
}
