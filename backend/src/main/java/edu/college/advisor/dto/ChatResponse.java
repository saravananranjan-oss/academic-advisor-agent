package edu.college.advisor.dto;

import java.util.List;

/**
 * @param planVerified  the final plan passed the backend self-check
 * @param planWarnings  things the student must know about a verified plan, e.g. a core subject left out
 * @param timeLimits    the student's time limits used for this answer, e.g. "classes must end by 1 PM", or null
 */
public record ChatResponse(String answer,
                           List<AgentStep> steps,
                           String model,
                           int toolCalls,
                           int problemsFound,
                           boolean planVerified,
                           List<String> planWarnings,
                           String timeLimits,
                           int tokensUsed,
                           long elapsedMs) {}
