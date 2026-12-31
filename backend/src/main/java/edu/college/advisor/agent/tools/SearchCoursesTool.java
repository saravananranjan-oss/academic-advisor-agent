package edu.college.advisor.agent.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.college.advisor.service.AcademicRecordService;
import edu.college.advisor.service.AcademicRecordService.CourseOffering;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class SearchCoursesTool implements AgentTool {

    private final AcademicRecordService records;
    private final JsonNode schema;

    public SearchCoursesTool(AcademicRecordService records, ObjectMapper mapper) throws Exception {
        this.records = records;
        this.schema = mapper.readTree("""
                {
                  "type": "object",
                  "properties": {
                    "semester": {"type": ["integer", "null"], "description": "Semester number. Leave out (or null) for the student's next semester."}
                  },
                  "additionalProperties": false
                }
                """);
    }

    @Override
    public String name() {
        return "SearchCoursesTool";
    }

    @Override
    public String description() {
        return "Lists the courses offered in a semester (default: the student's next semester) with credits, "
                + "type and elective area. status is 'eligible', 'missing prerequisite' (see "
                + "missingPrerequisites; cannot be taken) or 'already passed'.";
    }

    @Override
    public JsonNode parameters() {
        return schema;
    }

    @Override
    public ToolResult run(String studentId, JsonNode arguments) {
        int semester = arguments.path("semester").canConvertToInt() && arguments.path("semester").asInt() > 0
                ? arguments.path("semester").asInt()
                : records.nextSemester(studentId);
        List<CourseOffering> courses = records.offerings(studentId, semester);
        List<String> problems = courses.stream()
                .filter(c -> AcademicRecordService.MISSING_PREREQUISITE.equals(c.status()))
                .map(c -> "Missing prerequisite: " + c.code() + " " + c.name() + " needs "
                        + String.join(", ", c.missingPrerequisites()))
                .toList();
        return new ToolResult(Map.of("semester", semester, "courses", courses), problems);
    }
}
