package edu.college.advisor.repository;

import edu.college.advisor.entity.Course;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CourseRepository extends JpaRepository<Course, String> {
    List<Course> findBySemesterOrderByCourseTypeAscCodeAsc(int semester);
    List<Course> findByCodeIn(Collection<String> codes);
}
