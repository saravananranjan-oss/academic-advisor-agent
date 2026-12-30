package edu.college.advisor.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * One step of the agent loop, returned to the UI as the "agent trace".
 * type = "thinking" (the model's reasoning before acting), "tool_call", or "self_check"
 * (the backend's check of the final plan; problems is empty when it passed).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AgentStep(String type, String text, String tool, Object input, Object output, List<String> problems,
                        List<String> warnings) {

    public static AgentStep thinking(String text) {
        return new AgentStep("thinking", text, null, null, null, null, null);
    }

    public static AgentStep selfCheck(String text, List<String> problems) {
        return selfCheck(text, problems, List.of());
    }

    public static AgentStep selfCheck(String text, List<String> problems, List<String> warnings) {
        return new AgentStep("self_check", text, null, null, null, problems, warnings);
    }

    public static AgentStep toolCall(String tool, Object input, Object output, List<String> problems) {
        return new AgentStep("tool_call", null, tool, input, output, problems, null);
    }
}
