package edu.college.advisor.llm;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;

/**
 * A chat model that supports tool (function) calling, in the OpenAI-compatible message format.
 * The agent depends only on this interface, so the provider (Groq today) can be swapped
 * without touching the agent loop, and tests can use a scripted fake.
 */
public interface LlmClient {

    LlmReply chat(List<ObjectNode> messages, List<ObjectNode> tools);

    String modelName();

    /** One reply from the model: either tool calls to run, or a final text answer. */
    record LlmReply(String content, String reasoning, List<ToolCall> toolCalls, int totalTokens) {
        public boolean hasToolCalls() {
            return toolCalls != null && !toolCalls.isEmpty();
        }
    }

    /** A tool the model asked to run. {@code arguments} is the raw JSON string from the model. */
    record ToolCall(String id, String name, String arguments) {}
}
