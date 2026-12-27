package edu.college.advisor.repository;

import edu.college.advisor.entity.Enrollment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {
    List<Enrollment> findByStudentIdOrderBySemesterAscCourseCodeAsc(String studentId);
}
