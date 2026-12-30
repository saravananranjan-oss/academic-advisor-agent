package edu.college.advisor.agent.tools;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * One tool the agent can call. Guardrail: {@code studentId} is the authenticated student taken
 * from the JWT by the service. It is never read from the model's arguments.
 */
public interface AgentTool {

    String name();

    String description();

    /** JSON Schema of the arguments the model must send. */
    JsonNode parameters();

    ToolResult run(String studentId, JsonNode arguments);

    /**
     * What the agent loop knows about the current question. Built by AdvisorAgentService:
     * studentId from the JWT, question as the student typed it, limits from memory and the question.
     */
    record Context(String studentId, String question, edu.college.advisor.service.TimeLimits limits,
                   java.util.List<String> droppedCore) {}

    /** Called by the agent loop. Tools that need more than the student ID override this. */
    default ToolResult run(Context context, JsonNode arguments) {
        return run(context.studentId(), arguments);
    }

    /**
     * @param data     what is sent back to the model (and shown in the trace)
     * @param problems issues found in the data, e.g. a missing prerequisite or a clash, for the trace
     */
    record ToolResult(Object data, List<String> problems) {
        public static ToolResult ok(Object data) {
            return new ToolResult(data, List.of());
        }
    }
}
