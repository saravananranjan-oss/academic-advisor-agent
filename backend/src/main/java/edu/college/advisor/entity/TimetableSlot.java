package edu.college.advisor.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "timetable")
public class TimetableSlot {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "course_code")
    private String courseCode;
    @Column(name = "day_of_week")
    private String dayOfWeek;
    @Column(name = "start_hour")
    private int startHour;

    protected TimetableSlot() {}

    public String getCourseCode() { return courseCode; }
    public String getDayOfWeek() { return dayOfWeek; }
    public int getStartHour() { return startHour; }

    /** e.g. "Tue 10:00" */
    public String label() {
        return dayOfWeek + " " + (startHour < 10 ? "0" : "") + startHour + ":00";
    }
}
