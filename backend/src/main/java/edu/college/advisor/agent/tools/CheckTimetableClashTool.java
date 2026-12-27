package edu.college.advisor.agent.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.college.advisor.service.TimetableService;
import edu.college.advisor.service.TimetableService.ClashReport;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class CheckTimetableClashTool implements AgentTool {

    private final TimetableService timetable;
    private final JsonNode schema;

    public CheckTimetableClashTool(TimetableService timetable, ObjectMapper mapper) throws Exception {
        this.timetable = timetable;
        this.schema = mapper.readTree("""
                {
                  "type": "object",
                  "properties": {
                    "courseCodes": {
                      "type": "array",
                      "items": {"type": "string"},
                      "description": "Every course code in the proposed plan, e.g. [\\"CS501\\", \\"CS512\\"]"
                    }
                  },
                  "required": ["courseCodes"],
                  "additionalProperties": false
                }
                """);
    }

    @Override
    public String name() {
        return "CheckTimetableClashTool";
    }

    @Override
    public String description() {
        return "Checks a proposed plan against the timetable: weekly slots per course, total credits, "
                + "clashes (courses in the same slot) and noClashes. Call it again after every change.";
    }

    @Override
    public JsonNode parameters() {
        return schema;
    }

    @Override
    public ToolResult run(String studentId, JsonNode arguments) {
        List<String> codes = new ArrayList<>();
        arguments.path("courseCodes").forEach(n -> codes.add(n.asText().trim().toUpperCase()));
        ClashReport report = timetable.check(codes);
        List<String> problems = report.clashes().stream()
                .map(c -> "Timetable clash: " + String.join(" and ", c.courses()) + " on " + c.slot())
                .toList();
        return new ToolResult(report, problems);
    }
}
