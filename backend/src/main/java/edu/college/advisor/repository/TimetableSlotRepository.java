package edu.college.advisor.repository;

import edu.college.advisor.entity.TimetableSlot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface TimetableSlotRepository extends JpaRepository<TimetableSlot, Long> {
    List<TimetableSlot> findByCourseCodeIn(Collection<String> codes);
}
