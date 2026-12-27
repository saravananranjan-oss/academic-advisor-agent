package edu.college.advisor.agent.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.college.advisor.service.AcademicRecordService;
import edu.college.advisor.service.AcademicRecordService.Transcript;
import org.springframework.stereotype.Component;

@Component
public class GetTranscriptTool implements AgentTool {

    private final AcademicRecordService records;
    private final JsonNode schema;

    public GetTranscriptTool(AcademicRecordService records, ObjectMapper mapper) throws Exception {
        this.records = records;
        this.schema = mapper.readTree("""
                {"type": "object", "properties": {}, "additionalProperties": false}
                """);
    }

    @Override
    public String name() {
        return "GetTranscriptTool";
    }

    @Override
    public String description() {
        return "Returns the logged-in student's transcript: semesters completed, next semester, CGPA, "
                + "credits earned and passed courses as CODE:GRADE. No arguments.";
    }

    @Override
    public JsonNode parameters() {
        return schema;
    }

    @Override
    public ToolResult run(String studentId, JsonNode arguments) {
        Transcript t = records.transcript(studentId);
        return ToolResult.ok(t);
    }
}
