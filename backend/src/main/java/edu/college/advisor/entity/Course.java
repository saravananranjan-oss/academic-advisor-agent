package edu.college.advisor.entity;

import jakarta.persistence.*;

import java.util.Arrays;
import java.util.List;

@Entity
@Table(name = "course")
public class Course {
    @Id
    private String code;
    private String name;
    private int credits;
    @Column(name = "course_type")
    private String courseType;
    private int semester;
    private String category;
    /** Comma-separated course codes, e.g. "MA301,CS103". */
    private String prerequisites;

    protected Course() {}

    public String getCode() { return code; }
    public String getName() { return name; }
    public int getCredits() { return credits; }
    public String getCourseType() { return courseType; }
    public int getSemester() { return semester; }
    public String getCategory() { return category; }

    public List<String> getPrerequisiteCodes() {
        if (prerequisites == null || prerequisites.isBlank()) return List.of();
        return Arrays.stream(prerequisites.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
