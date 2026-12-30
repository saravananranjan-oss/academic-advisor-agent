package edu.college.advisor.service;

import edu.college.advisor.entity.AgentMemory;
import edu.college.advisor.repository.AgentMemoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

/**
 * The agent's long-term memory for one student: the last plan that passed the self-check and the
 * student's time limits. Written only by the backend (AdvisorAgentService), never by a tool.
 */
@Service
public class AgentMemoryService {

    private final AgentMemoryRepository repo;

    public AgentMemoryService(AgentMemoryRepository repo) {
        this.repo = repo;
    }

    /** droppedCore: core subjects the student chose to leave out (the agent must still warn them) */
    public record Memory(List<String> lastPlan, TimeLimits limits, List<String> droppedCore) {
        public boolean isEmpty() {
            return lastPlan.isEmpty() && limits.isEmpty() && droppedCore.isEmpty();
        }
    }

    @Transactional(readOnly = true)
    public Memory get(String studentId) {
        return repo.findById(studentId)
                .map(m -> new Memory(split(m.getPlanCodes()),
                        new TimeLimits(m.getLatestEndHour(), m.getEarliestStartHour(), split(m.getDaysOff())),
                        split(m.getDroppedCore())))
                .orElse(new Memory(List.of(), TimeLimits.NONE, List.of()));
    }

    @Transactional(readOnly = true)
    public TimeLimits limits(String studentId) {
        return get(studentId).limits();
    }

    @Transactional
    public void saveLimits(String studentId, TimeLimits limits) {
        AgentMemory m = repo.findById(studentId).orElseGet(() -> new AgentMemory(studentId));
        m.setLatestEndHour(limits.latestEndHour());
        m.setEarliestStartHour(limits.earliestStartHour());
        m.setDaysOff(limits.daysOff().isEmpty() ? null : String.join(",", limits.daysOff()));
        repo.save(m);
    }

    /** @param droppedCore core subjects this verified plan leaves out (the student was warned) */
    @Transactional
    public void savePlan(String studentId, List<String> planCodes, List<String> droppedCore) {
        AgentMemory m = repo.findById(studentId).orElseGet(() -> new AgentMemory(studentId));
        m.setPlanCodes(String.join(",", planCodes));
        m.setDroppedCore(droppedCore.isEmpty() ? null : String.join(",", droppedCore));
        repo.save(m);
    }

    @Transactional
    public void clear(String studentId) {
        repo.deleteById(studentId);
    }

    private static List<String> split(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return Arrays.stream(csv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
