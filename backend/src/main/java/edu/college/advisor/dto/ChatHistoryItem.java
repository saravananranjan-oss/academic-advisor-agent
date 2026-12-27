package edu.college.advisor.dto;

import java.time.Instant;

public record ChatHistoryItem(String role, String content, Instant createdAt) {}
