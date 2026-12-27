package edu.college.advisor.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Note: no studentId field. The student always comes from the JWT. */
public record ChatRequest(@NotBlank @Size(max = 1000) String message) {}
