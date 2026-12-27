package edu.college.advisor.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "enrollment")
public class Enrollment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "student_id")
    private String studentId;
    @Column(name = "course_code")
    private String courseCode;
    private int semester;
    private String grade;

    protected Enrollment() {}

    public Long getId() { return id; }
    public String getStudentId() { return studentId; }
    public String getCourseCode() { return courseCode; }
    public int getSemester() { return semester; }
    public String getGrade() { return grade; }

    public boolean isPassed() {
        return grade != null && !grade.equalsIgnoreCase("F") && !grade.equalsIgnoreCase("U");
    }
}
