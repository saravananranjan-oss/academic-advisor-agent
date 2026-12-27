package edu.college.advisor.dto;

import java.util.List;

public record ChatResponse(String answer,
                           List<AgentStep> steps,
                           String model,
                           int toolCalls,
                           int problemsFound,
                           boolean planVerified,
                           int tokensUsed,
                           long elapsedMs) {}
