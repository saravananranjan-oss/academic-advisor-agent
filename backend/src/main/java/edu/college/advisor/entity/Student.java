package edu.college.advisor.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "student")
public class Student {
    @Id
    private String id;
    private String name;
    private String program;
    @Column(name = "semesters_completed")
    private int semestersCompleted;
    @Column(name = "advisor_name")
    private String advisorName;

    protected Student() {}

    public String getId() { return id; }
    public String getName() { return name; }
    public String getProgram() { return program; }
    public int getSemestersCompleted() { return semestersCompleted; }
    public String getAdvisorName() { return advisorName; }
}
