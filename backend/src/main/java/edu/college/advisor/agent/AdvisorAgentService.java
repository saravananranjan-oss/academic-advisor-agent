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
import edu.college.advisor.agent.tools.CheckTimetableClashTool;
import edu.college.advisor.service.AgentMemoryService;
import edu.college.advisor.service.AgentMemoryService.Memory;
import edu.college.advisor.service.ChatHistoryService;
import edu.college.advisor.service.PlanCheckService.PlanCheck;
import edu.college.advisor.service.TimeLimitParser;
import edu.college.advisor.service.TimeLimits;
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
 *
 * Memory: the last few chat messages, plus agent_memory (the last plan that passed the self-check
 * and the student's time limits), which is sent to the model on every question.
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
    private final AgentMemoryService memory;
    private static final int MAX_CORRECTIONS = 2;

    public AdvisorAgentService(LlmClient llm, List<AgentTool> tools, ChatHistoryService history, ObjectMapper mapper,
                               PlanVerifier verifier, AgentMemoryService memory,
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
        this.memory = memory;
        this.toolSchemas = this.tools.values().stream().map(this::schemaOf).toList();
    }

    public List<String> toolNames() {
        return List.copyOf(tools.keySet());
    }

    public ChatResponse ask(String studentId, String question) {
        long start = System.currentTimeMillis();
        Memory saved = memory.get(studentId);
        // Time limits in the student's own words are read in code, so the self-check never misses them
        TimeLimitParser.Result said = TimeLimitParser.parse(question);
        TimeLimits limits = said.clear() ? TimeLimits.NONE : saved.limits().and(said.limits());
        if (!limits.equals(saved.limits())) memory.saveLimits(studentId, limits);

        List<ObjectNode> messages = new ArrayList<>();
        messages.add(message("system", SystemPrompt.TEXT));
        String memoryNote = memoryNote(saved, limits);
        if (memoryNote != null) messages.add(message("system", memoryNote));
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
        int planChecks = 0;
        int emptyReplies = 0;
        boolean planVerified = false;
        List<String> warnings = List.of();
        // Every problem the self-check found in this question, so a rewrite does not undo an earlier fix
        LinkedHashSet<String> earlierIssues = new LinkedHashSet<>();

        for (int round = 0; round < maxSteps && answer == null; round++) {
            LlmReply reply = llm.chat(messages, toolSchemas);
            tokens += reply.totalTokens();
            if (reply.reasoning() != null) {
                steps.add(AgentStep.thinking(reply.reasoning()));
            }
            if (!reply.hasToolCalls() && (reply.content() == null || reply.content().isBlank())) {
                // The model sometimes ends a turn with neither a tool call nor text: ask it to answer
                if (++emptyReplies > 2) break;
                messages.add(message("user", "[Automatic] Your reply was empty. Continue: call a tool or answer"
                        + " the student in the required format."));
                continue;
            }
            if (!reply.hasToolCalls()) {
                PlanVerifier.Verdict reviewed = verifier.review(studentId, question, reply.content(), limits,
                        saved.droppedCore());
                final PlanVerifier.Verdict verdict = !reviewed.hasPlan() || planChecks > 0 ? reviewed
                        : reviewed.withIssue("You did not check any plan with CheckTimetableClashTool. Check the"
                            + " plan the student asked for and your final plan, and base your explanations on the results.");
                if (verdict.hasPlan() && !verdict.passed() && corrections < MAX_CORRECTIONS) {
                    // Self-check failed: send the problems back and let the agent fix its own plan
                    corrections++;
                    steps.add(AgentStep.selfCheck("Backend self-check of the final plan " + verdict.planCodes()
                            + " failed. Sent back to the agent to fix.", verdict.issues()));
                    messages.add(message("assistant", reply.content()));
                    List<String> before = earlierIssues.stream().filter(i -> !verdict.issues().contains(i)).toList();
                    messages.add(message("user", "[Automatic plan check] Your final plan breaks these rules: "
                            + String.join(" ", verdict.issues())
                            + (before.isEmpty() ? "" : " Your new answer must also still handle what was found"
                              + " earlier: " + String.join(" ", before))
                            + " Fix it, check the new plan, and answer again in the same format."));
                    earlierIssues.addAll(verdict.issues());
                    continue;
                }
                answer = reply.content();
                if (verdict.hasPlan()) {
                    planVerified = verdict.passed();
                    warnings = verdict.warnings();
                    if (planVerified) memory.savePlan(studentId, verdict.planCodes(), verdict.missingCoreCodes());
                    steps.add(AgentStep.selfCheck(verdict.passed()
                            ? "Backend self-check passed: the final plan " + verdict.planCodes() + " has no clashes,"
                              + " no missing prerequisites, " + (limits.isEmpty() ? "" : "fits the student's time limits ("
                              + limits.describe() + "), ") + "at most 24 credits, and every core subject"
                              + " and requested subject is in the plan or explained."
                              + (warnings.isEmpty() ? "" : " With a warning.")
                            : "Backend self-check still failing after " + MAX_CORRECTIONS + " corrections.",
                            verdict.issues(), warnings));
                    if (!planVerified) {
                        // Never hand over a broken plan as if it were fine
                        answer = "> **This plan did not pass the automatic check.** Problems: "
                                + String.join(" ", verdict.issues()) + " Please ask again or change your request.\n\n"
                                + answer;
                    }
                }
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
                        // guardrail: studentId from the JWT, never from the model's arguments
                        result = tool.run(new AgentTool.Context(studentId, question, limits, saved.droppedCore()), args);
                    } catch (RuntimeException e) {
                        log.warn("Tool {} failed", call.name(), e);
                        result = new ToolResult(Map.of("error", "Tool failed: " + e.getMessage()), List.of());
                    }
                }
                problems += result.problems().size();
                if ("CheckTimetableClashTool".equals(call.name()) && result.data() instanceof PlanCheck) {
                    planChecks++;
                    // Limits the model understood from the student: saved by the backend, not by the tool
                    TimeLimits stricter = limits.and(CheckTimetableClashTool.limitsFrom(args));
                    if (!stricter.equals(limits)) {
                        limits = stricter;
                        memory.saveLimits(studentId, limits);
                    }
                }
                steps.add(AgentStep.toolCall(call.name(), args, result.data(), result.problems()));
                messages.add(toolResultMessage(call.id(), result.data()));
            }
        }

        if (answer == null) {
            answer = emptyReplies > 2
                    ? "The AI model gave no answer. Please ask again."
                    : "I could not finish the plan within " + maxSteps + " steps. Please ask again.";
        }
        history.saveExchange(studentId, question, answer);
        return new ChatResponse(answer, steps, llm.modelName(), toolCalls, problems,
                planVerified, warnings, limits.isEmpty() ? null : limits.describe(), tokens,
                System.currentTimeMillis() - start);
    }

    /** What the backend remembers for this student, sent to the model as a short system message. */
    private static String memoryNote(Memory saved, TimeLimits limits) {
        if (saved.lastPlan().isEmpty() && limits.isEmpty() && saved.droppedCore().isEmpty()) return null;
        StringBuilder sb = new StringBuilder("Saved memory (kept by the backend, more reliable than the chat):");
        if (!saved.lastPlan().isEmpty()) {
            sb.append("\n- Last plan that passed the self-check: ").append(String.join(", ", saved.lastPlan()));
        }
        if (!saved.droppedCore().isEmpty()) {
            sb.append("\n- Core subjects the student chose to leave out (keep them out unless asked, and warn): ")
                    .append(String.join(", ", saved.droppedCore()));
        }
        if (!limits.isEmpty()) {
            sb.append("\n- Student's time limits: ").append(limits.describe());
        }
        return sb.toString();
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
