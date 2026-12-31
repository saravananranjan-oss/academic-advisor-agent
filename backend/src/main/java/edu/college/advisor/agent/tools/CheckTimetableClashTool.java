package edu.college.advisor.agent.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.college.advisor.service.AgentMemoryService;
import edu.college.advisor.service.PlanCheckService;
import edu.college.advisor.service.PlanCheckService.PlanCheck;
import edu.college.advisor.service.TimeLimits;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Checks a draft plan with the same rules as the backend self-check. Read-only: the time limits the
 * agent passes are used for this check; AdvisorAgentService (not this tool) saves them to memory.
 */
@Component
public class CheckTimetableClashTool implements AgentTool {

    private final PlanCheckService planCheck;
    private final AgentMemoryService memory;
    private final JsonNode schema;

    public CheckTimetableClashTool(PlanCheckService planCheck, AgentMemoryService memory, ObjectMapper mapper)
            throws Exception {
        this.planCheck = planCheck;
        this.memory = memory;
        this.schema = mapper.readTree("""
                {
                  "type": "object",
                  "properties": {
                    "courseCodes": {
                      "type": "array",
                      "items": {"type": "string"},
                      "description": "Every course code in the proposed plan, e.g. [\\"CS501\\", \\"CS512\\"]"
                    },
                    "timeLimits": {
                      "type": "object",
                      "description": "Only if the student said when they can or cannot attend. Saved limits are always applied too.",
                      "properties": {
                        "latestEndHour": {"type": "integer", "description": "Classes must end by this hour, 24h. 'No classes after 1 PM' = 13"},
                        "earliestStartHour": {"type": "integer", "description": "No class may start before this hour, 24h"},
                        "daysOff": {"type": "array", "items": {"type": "string", "enum": ["Mon", "Tue", "Wed", "Thu", "Fri"]}}
                      },
                      "additionalProperties": false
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
        return "Checks a proposed plan with the same rules as the final self-check: weekly slots, clashes, the "
                + "student's time limits, prerequisites, total credits (max 24) and core subjects left out "
                + "(missingCore: add them back), core subjects the student chose to drop (coreDroppedByStudent: allowed, "
                + "warn them), and subjects the student asked for that are not in the plan (askedForButNotInPlan: explain "
                + "each in your answer). ok is true only when nothing is wrong. Call it after every change.";
    }

    @Override
    public JsonNode parameters() {
        return schema;
    }

    /** The time limits in the model's arguments, or NONE. */
    public static TimeLimits limitsFrom(JsonNode arguments) {
        JsonNode t = arguments == null ? null : arguments.path("timeLimits");
        if (t == null || !t.isObject()) return TimeLimits.NONE;
        Integer end = hour(t.path("latestEndHour"));
        Integer start = hour(t.path("earliestStartHour"));
        List<String> days = new ArrayList<>();
        t.path("daysOff").forEach(d -> {
            String v = d.asText().trim();
            if (v.length() >= 3) {
                String day = v.substring(0, 1).toUpperCase(Locale.ROOT) + v.substring(1, 3).toLowerCase(Locale.ROOT);
                if (TimeLimits.DAYS.contains(day) && !days.contains(day)) days.add(day);
            }
        });
        return new TimeLimits(end, start, TimeLimits.DAYS.stream().filter(days::contains).toList());
    }

    private static Integer hour(JsonNode n) {
        return n.canConvertToInt() && n.asInt() >= 0 && n.asInt() <= 24 ? n.asInt() : null;
    }

    @Override
    public ToolResult run(String studentId, JsonNode arguments) {
        AgentMemoryService.Memory saved = memory.get(studentId);
        return run(new Context(studentId, null, saved.limits(), saved.droppedCore()), arguments);
    }

    @Override
    public ToolResult run(Context context, JsonNode arguments) {
        List<String> codes = new ArrayList<>();
        arguments.path("courseCodes").forEach(n -> codes.add(n.asText()));
        TimeLimits limits = context.limits().and(limitsFrom(arguments));
        PlanCheck check = planCheck.check(context.studentId(), codes, limits, context.question(), context.droppedCore());
        List<String> problems = new ArrayList<>(check.errors());
        check.missingCore().forEach(c -> problems.add("Core subject left out: " + c.code() + " " + c.name() + "."));
        return new ToolResult(check, problems);
    }
}
