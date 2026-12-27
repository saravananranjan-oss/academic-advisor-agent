package edu.college.advisor.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.college.advisor.agent.tools.AgentTool;
import edu.college.advisor.agent.tools.AgentTool.ToolResult;
import edu.college.advisor.dto.AgentStep;
import edu.college.advisor.dto.ChatResponse;
import edu.college.advisor.entity.ChatMessage;
import edu.college.advisor.llm.LlmClient;
import edu.college.advisor.llm.LlmClient.LlmReply;
import edu.college.advisor.llm.LlmClient.ToolCall;
import edu.college.advisor.service.ChatHistoryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The agent: LLM + tools + loop (ReAct).
 * Each turn the model either asks for tools (we run them and send the results back) or gives
 * the final answer. The student ID comes from the caller (the JWT), never from the model.
 */
@Service
public class AdvisorAgentService {

    private static final Logger log = LoggerFactory.getLogger(AdvisorAgentService.class);

    private final LlmClient llm;
    private final Map<String, AgentTool> tools;
    private final List<ObjectNode> toolSchemas;
    private final ChatHistoryService history;
    private final ObjectMapper mapper;
    private final int maxSteps;
    private final int historyMessages;
    private final PlanVerifier verifier;
    private static final int MAX_CORRECTIONS = 2;

    public AdvisorAgentService(LlmClient llm, List<AgentTool> tools, ChatHistoryService history, ObjectMapper mapper,
                               PlanVerifier verifier,
                               @Value("${advisor.agent.max-steps}") int maxSteps,
                               @Value("${advisor.agent.history-messages}") int historyMessages) {
        this.llm = llm;
        this.tools = tools.stream().collect(Collectors.toMap(AgentTool::name, Function.identity(),
                (a, b) -> a, LinkedHashMap::new));
        this.history = history;
        this.mapper = mapper;
        this.maxSteps = maxSteps;
        this.historyMessages = historyMessages;
        this.verifier = verifier;
        this.toolSchemas = this.tools.values().stream().map(this::schemaOf).toList();
    }

    public List<String> toolNames() {
        return List.copyOf(tools.keySet());
    }

    public ChatResponse ask(String studentId, String question) {
        long start = System.currentTimeMillis();
        List<ObjectNode> messages = new ArrayList<>();
        messages.add(message("system", SystemPrompt.TEXT));
        for (ChatMessage m : history.recent(studentId, historyMessages)) {
            messages.add(message(m.getRole(), m.getContent()));
        }
        messages.add(message("user", question));

        List<AgentStep> steps = new ArrayList<>();
        String answer = null;
        int toolCalls = 0;
        int problems = 0;
        int tokens = 0;
        int corrections = 0;
        boolean planVerified = false;
        Set<String> lastCheckedCodes = null;

        for (int round = 0; round < maxSteps && answer == null; round++) {
            LlmReply reply = llm.chat(messages, toolSchemas);
            tokens += reply.totalTokens();
            if (reply.reasoning() != null) {
                steps.add(AgentStep.thinking(reply.reasoning()));
            }
            if (!reply.hasToolCalls()) {
                PlanVerifier.Verdict verdict = verifier.review(studentId, reply.content(), lastCheckedCodes);
                if (verdict.hasPlan() && !verdict.passed() && corrections < MAX_CORRECTIONS) {
                    // Self-check failed: send the problems back and let the agent fix its own plan
                    corrections++;
                    steps.add(AgentStep.selfCheck("Backend self-check of the final plan " + verdict.planCodes()
                            + " failed. Sent back to the agent to fix.", verdict.issues()));
                    messages.add(message("assistant", reply.content()));
                    messages.add(message("user", "[Automatic plan check] Your final plan is not ready: "
                            + String.join(" ", verdict.issues())
                            + " Fix the plan, call CheckTimetableClashTool with the exact final plan, then answer again"
                            + " in the same format, and mention the fix under Problems found."));
                    continue;
                }
                if (verdict.hasPlan()) {
                    planVerified = verdict.passed();
                    steps.add(AgentStep.selfCheck(verdict.passed()
                            ? "Backend self-check passed: the final plan " + verdict.planCodes()
                              + " has no clashes, no missing prerequisites, and matches the last timetable check."
                            : "Backend self-check still failing after " + MAX_CORRECTIONS + " corrections.",
                            verdict.issues()));
                }
                answer = reply.content();
                break;
            }
            messages.add(assistantToolCallMessage(reply));
            for (ToolCall call : reply.toolCalls()) {
                toolCalls++;
                JsonNode args = parseArguments(call.arguments());
                AgentTool tool = tools.get(call.name());
                ToolResult result;
                if (tool == null) {
                    result = new ToolResult(Map.of("error", "Unknown tool " + call.name()
                            + ". Available tools: " + tools.keySet()), List.of());
                } else {
                    try {
                        result = tool.run(studentId, args);   // guardrail: studentId from the JWT
                    } catch (RuntimeException e) {
                        log.warn("Tool {} failed", call.name(), e);
                        result = new ToolResult(Map.of("error", "Tool failed: " + e.getMessage()), List.of());
                    }
                }
                problems += result.problems().size();
                if ("CheckTimetableClashTool".equals(call.name()) && result.data() instanceof
                        edu.college.advisor.service.TimetableService.ClashReport report) {
                    lastCheckedCodes = report.courses().stream().map(c -> c.code()).collect(Collectors.toSet());
                }
                steps.add(AgentStep.toolCall(call.name(), args, result.data(), result.problems()));
                messages.add(toolResultMessage(call.id(), result.data()));
            }
        }

        if (answer == null) {
            answer = "I could not finish the plan within " + maxSteps + " steps. Please ask again.";
        }
        history.saveExchange(studentId, question, answer);
        return new ChatResponse(answer, steps, llm.modelName(), toolCalls, problems,
                planVerified, tokens, System.currentTimeMillis() - start);
    }

    private ObjectNode schemaOf(AgentTool tool) {
        ObjectNode fn = mapper.createObjectNode();
        fn.put("name", tool.name());
        fn.put("description", tool.description());
        fn.set("parameters", tool.parameters());
        ObjectNode wrapper = mapper.createObjectNode();
        wrapper.put("type", "function");
        wrapper.set("function", fn);
        return wrapper;
    }

    private ObjectNode message(String role, String content) {
        ObjectNode m = mapper.createObjectNode();
        m.put("role", role);
        m.put("content", content);
        return m;
    }

    private ObjectNode assistantToolCallMessage(LlmReply reply) {
        ObjectNode m = mapper.createObjectNode();
        m.put("role", "assistant");
        if (reply.content() != null) m.put("content", reply.content());
        ArrayNode calls = m.putArray("tool_calls");
        for (ToolCall c : reply.toolCalls()) {
            ObjectNode call = calls.addObject();
            call.put("id", c.id());
            call.put("type", "function");
            call.putObject("function").put("name", c.name()).put("arguments", c.arguments());
        }
        return m;
    }

    private ObjectNode toolResultMessage(String callId, Object data) {
        ObjectNode m = mapper.createObjectNode();
        m.put("role", "tool");
        m.put("tool_call_id", callId);
        try {
            m.put("content", mapper.writeValueAsString(data));
        } catch (Exception e) {
            m.put("content", "{\"error\":\"could not serialise result\"}");
        }
        return m;
    }

    private JsonNode parseArguments(String raw) {
        try {
            JsonNode n = mapper.readTree(raw == null || raw.isBlank() ? "{}" : raw);
            return n.isObject() ? n : mapper.createObjectNode();
        } catch (Exception e) {
            return mapper.createObjectNode();
        }
    }
}
