package edu.college.advisor.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Calls Groq's OpenAI-compatible Chat Completions API with tool calling.
 * Only the backend talks to Groq; the API key never reaches the browser.
 */
@Component
public class GroqClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(GroqClient.class);
    private static final int MAX_ATTEMPTS = 4;
    private static final long MAX_WAIT_MS = 30_000;

    private final RestClient http;
    private final ObjectMapper mapper;
    private final String apiKey;
    private final String model;
    private final int maxTokens;
    private final double temperature;
    private final String reasoningEffort;

    public GroqClient(RestClient.Builder builder,
                      ObjectMapper mapper,
                      @Value("${advisor.llm.base-url}") String baseUrl,
                      @Value("${advisor.llm.api-key:}") String apiKey,
                      @Value("${advisor.llm.model}") String model,
                      @Value("${advisor.llm.max-tokens}") int maxTokens,
                      @Value("${advisor.llm.temperature}") double temperature,
                      @Value("${advisor.llm.reasoning-effort:}") String reasoningEffort) {
        HttpClient jdk = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .proxy(ProxySelector.getDefault())
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(jdk);
        factory.setReadTimeout(Duration.ofSeconds(90));
        this.http = builder.baseUrl(baseUrl).requestFactory(factory).build();
        this.mapper = mapper;
        this.apiKey = apiKey;
        this.model = model;
        this.maxTokens = maxTokens;
        this.temperature = temperature;
        this.reasoningEffort = reasoningEffort;
    }

    @Override
    public String modelName() {
        return model;
    }

    @Override
    public LlmReply chat(List<ObjectNode> messages, List<ObjectNode> tools) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new LlmException("GROQ_API_KEY is not set. Create a key at console.groq.com and set it "
                    + "as an environment variable before starting the backend.");
        }
        ObjectNode body = mapper.createObjectNode();
        body.put("model", model);
        body.set("messages", mapper.valueToTree(messages));
        if (!tools.isEmpty()) {
            body.set("tools", mapper.valueToTree(tools));
            body.put("tool_choice", "auto");
        }
        body.put("max_completion_tokens", maxTokens);   // guardrail: always cap tokens
        body.put("temperature", temperature);
        if (reasoningEffort != null && !reasoningEffort.isBlank()) {
            body.put("reasoning_effort", reasoningEffort);   // fewer reasoning tokens (gpt-oss models)
        }

        JsonNode response = send(body);
        JsonNode message = response.path("choices").path(0).path("message");
        List<ToolCall> calls = new ArrayList<>();
        for (JsonNode tc : message.path("tool_calls")) {
            calls.add(new ToolCall(tc.path("id").asText(),
                    tc.path("function").path("name").asText(),
                    tc.path("function").path("arguments").asText("{}")));
        }
        return new LlmReply(textOrNull(message.path("content")), textOrNull(message.path("reasoning")), calls,
                response.path("usage").path("total_tokens").asInt(0));
    }

    private JsonNode send(ObjectNode body) {
        RuntimeException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return http.post()
                        .uri("/chat/completions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(JsonNode.class);
            } catch (RestClientResponseException e) {
                int status = e.getStatusCode().value();
                String detail = e.getResponseBodyAsString();
                // 429 = rate limited, 5xx = Groq side, 400 tool_use_failed = model produced a bad tool call
                boolean retryable = status == 429 || status >= 500
                        || (status == 400 && detail.contains("tool_use_failed"));
                last = new LlmException("Groq API returned HTTP " + status + ": " + abbreviate(detail), e);
                if (!retryable) break;
                long waitMs = status == 429 ? retryAfterMs(e) : 1000L * attempt;
                log.warn("Groq call failed (HTTP {}), attempt {}/{}, retrying in {} ms", status, attempt, MAX_ATTEMPTS, waitMs);
                sleep(waitMs);
            } catch (RestClientException e) {
                last = new LlmException("Could not reach the Groq API: " + e.getMessage(), e);
                sleep(1000L * attempt);
            }
        }
        throw last;
    }

    private static String textOrNull(JsonNode node) {
        return node == null || node.isNull() || node.isMissingNode() || node.asText().isBlank() ? null : node.asText();
    }

    private static String abbreviate(String s) {
        return s == null ? "" : (s.length() > 300 ? s.substring(0, 300) + "..." : s);
    }

    /** Groq's free tier limits tokens per minute; wait as long as its Retry-After header says. */
    private static long retryAfterMs(RestClientResponseException e) {
        String header = e.getResponseHeaders() == null ? null : e.getResponseHeaders().getFirst("retry-after");
        double seconds = 5;
        if (header != null) {
            try {
                seconds = Double.parseDouble(header.trim());
            } catch (NumberFormatException ignored) {
                // keep the default
            }
        } else {
            Matcher m = TRY_AGAIN.matcher(e.getResponseBodyAsString());
            if (m.find()) seconds = Double.parseDouble(m.group(1));
        }
        return Math.min(MAX_WAIT_MS, (long) (seconds * 1000) + 500);
    }

    private static final Pattern TRY_AGAIN = Pattern.compile("try again in ([0-9.]+)s");

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
