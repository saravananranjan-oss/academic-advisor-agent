package edu.college.advisor.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "chat_message")
public class ChatMessage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "student_id")
    private String studentId;
    /** "user" or "assistant" */
    private String role;
    @Column(columnDefinition = "TEXT")
    private String content;
    @Column(name = "created_at")
    private Instant createdAt;

    protected ChatMessage() {}

    public ChatMessage(String studentId, String role, String content) {
        this(studentId, role, content, Instant.now());
    }

    public ChatMessage(String studentId, String role, String content, Instant createdAt) {
        this.studentId = studentId;
        this.role = role;
        this.content = content;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public String getStudentId() { return studentId; }
    public String getRole() { return role; }
    public String getContent() { return content; }
    public Instant getCreatedAt() { return createdAt; }
}
