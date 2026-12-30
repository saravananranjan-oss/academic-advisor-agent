package edu.college.advisor.entity;

import jakarta.persistence.*;

import java.time.Instant;

/** One row per student: what the agent must remember between questions. */
@Entity
@Table(name = "agent_memory")
public class AgentMemory {
    @Id
    @Column(name = "student_id")
    private String studentId;
    @Column(name = "plan_codes")
    private String planCodes;
    @Column(name = "latest_end_hour")
    private Integer latestEndHour;
    @Column(name = "earliest_start_hour")
    private Integer earliestStartHour;
    @Column(name = "days_off")
    private String daysOff;
    @Column(name = "dropped_core")
    private String droppedCore;
    @Column(name = "updated_at")
    private Instant updatedAt;

    protected AgentMemory() {}

    public AgentMemory(String studentId) {
        this.studentId = studentId;
        this.updatedAt = Instant.now();
    }

    public String getStudentId() { return studentId; }
    public String getPlanCodes() { return planCodes; }
    public Integer getLatestEndHour() { return latestEndHour; }
    public Integer getEarliestStartHour() { return earliestStartHour; }
    public String getDaysOff() { return daysOff; }
    public String getDroppedCore() { return droppedCore; }

    public void setPlanCodes(String planCodes) { this.planCodes = planCodes; touch(); }
    public void setLatestEndHour(Integer h) { this.latestEndHour = h; touch(); }
    public void setEarliestStartHour(Integer h) { this.earliestStartHour = h; touch(); }
    public void setDaysOff(String daysOff) { this.daysOff = daysOff; touch(); }
    public void setDroppedCore(String droppedCore) { this.droppedCore = droppedCore; touch(); }

    private void touch() { this.updatedAt = Instant.now(); }
}
