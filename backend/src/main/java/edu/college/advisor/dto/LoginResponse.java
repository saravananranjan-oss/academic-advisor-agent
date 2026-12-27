package edu.college.advisor.dto;

public record LoginResponse(String token, String role, String studentId, String name) {}
