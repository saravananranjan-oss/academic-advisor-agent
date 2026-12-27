package edu.college.advisor.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "app_user")
public class AppUser {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String username;
    @Column(name = "password_hash")
    private String passwordHash;
    /** STUDENT or ADVISOR */
    private String role;
    @Column(name = "student_id")
    private String studentId;

    protected AppUser() {}

    public AppUser(String username, String passwordHash, String role, String studentId) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.role = role;
        this.studentId = studentId;
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public String getRole() { return role; }
    public String getStudentId() { return studentId; }
}
