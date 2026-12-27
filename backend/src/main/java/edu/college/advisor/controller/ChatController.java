package edu.college.advisor.controller;

import edu.college.advisor.agent.AdvisorAgentService;
import edu.college.advisor.dto.ChatHistoryItem;
import edu.college.advisor.dto.ChatRequest;
import edu.college.advisor.dto.ChatResponse;
import edu.college.advisor.service.ChatHistoryService;
import edu.college.advisor.service.ChatRateLimiter;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final AdvisorAgentService agent;
    private final ChatHistoryService history;
    private final ChatRateLimiter limiter;

    public ChatController(AdvisorAgentService agent, ChatHistoryService history, ChatRateLimiter limiter) {
        this.agent = agent;
        this.history = history;
        this.limiter = limiter;
    }

    @PostMapping
    public ChatResponse chat(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChatRequest req) {
        String studentId = studentId(jwt);
        if (!limiter.tryAcquire(studentId)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many questions in one minute. Please wait a moment.");
        }
        return agent.ask(studentId, req.message().trim());
    }

    @GetMapping("/history")
    public List<ChatHistoryItem> history(@AuthenticationPrincipal Jwt jwt) {
        return history.all(studentId(jwt)).stream()
                .map(m -> new ChatHistoryItem(m.getRole(), m.getContent(), m.getCreatedAt()))
                .toList();
    }

    @DeleteMapping("/history")
    public void clear(@AuthenticationPrincipal Jwt jwt) {
        history.clear(studentId(jwt));
    }

    /** Guardrail: the student ID comes only from the signed token. */
    private static String studentId(Jwt jwt) {
        String id = jwt.getClaimAsString("studentId");
        if (id == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not a student account");
        return id;
    }
}
