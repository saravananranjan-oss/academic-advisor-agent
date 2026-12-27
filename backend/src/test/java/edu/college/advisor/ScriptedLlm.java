package edu.college.advisor;

import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.college.advisor.llm.LlmClient;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** A fake LLM that replays scripted replies and records every request. No network, no cost. */
public class ScriptedLlm implements LlmClient {

    private final Deque<LlmReply> replies = new ArrayDeque<>();
    public final List<List<ObjectNode>> requests = new ArrayList<>();
    private int ids;

    public ScriptedLlm callTools(ToolCallSpec... calls) {
        List<ToolCall> list = new ArrayList<>();
        for (ToolCallSpec c : calls) list.add(new ToolCall("call_" + (++ids), c.name(), c.args()));
        replies.add(new LlmReply(null, "scripted reasoning", list, 100));
        return this;
    }

    public ScriptedLlm answer(String text) {
        replies.add(new LlmReply(text, null, List.of(), 100));
        return this;
    }

    public static ToolCallSpec tool(String name, String args) {
        return new ToolCallSpec(name, args);
    }

    public record ToolCallSpec(String name, String args) {}

    @Override
    public LlmReply chat(List<ObjectNode> messages, List<ObjectNode> tools) {
        requests.add(messages.stream().map(ObjectNode::deepCopy).toList());
        if (replies.isEmpty()) throw new IllegalStateException("ScriptedLlm ran out of replies");
        return replies.poll();
    }

    @Override
    public String modelName() {
        return "scripted";
    }
}
