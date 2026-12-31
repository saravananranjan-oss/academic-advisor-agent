package edu.college.advisor.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import edu.college.advisor.entity.Course;
import edu.college.advisor.entity.Enrollment;
import edu.college.advisor.entity.Student;
import edu.college.advisor.entity.TimetableSlot;
import edu.college.advisor.repository.CourseRepository;
import edu.college.advisor.repository.EnrollmentRepository;
import edu.college.advisor.repository.StudentRepository;
import edu.college.advisor.repository.TimetableSlotRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Read-only access to a student's academic record. Used by the agent tools. */
@Service
@Transactional(readOnly = true)
public class AcademicRecordService {

    private static final Map<String, Integer> GRADE_POINTS = Map.of(
            "A+", 10, "A", 9, "B+", 8, "B", 7, "C", 6, "D", 5, "F", 0, "U", 0);

    private final StudentRepository students;
    private final CourseRepository courses;
    private final EnrollmentRepository enrollments;
    private final TimetableSlotRepository timetable;

    public AcademicRecordService(StudentRepository students, CourseRepository courses,
                                 EnrollmentRepository enrollments, TimetableSlotRepository timetable) {
        this.students = students;
        this.courses = courses;
        this.enrollments = enrollments;
        this.timetable = timetable;
    }

    /** Kept compact on purpose: every tool result is sent back to the LLM on each step. */
    public record Transcript(String studentId, String name, String program, int semestersCompleted,
                             int nextSemester, BigDecimal cgpa, int creditsEarned,
                             /** "CODE:GRADE", e.g. "MA102:B+" */
                             List<String> passedCourses) {}

    public static final String ELIGIBLE = "eligible";
    public static final String MISSING_PREREQUISITE = "missing prerequisite";
    public static final String ALREADY_PASSED = "already passed";

    /** slots: the weekly one-hour classes, e.g. "Tue 10:00", so the agent can plan around time limits */
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public record CourseOffering(String code, String name, int credits, String type, String category,
                                 List<String> slots, List<String> missingPrerequisites, String status) {}

    public Transcript transcript(String studentId) {
        Student s = students.findById(studentId)
                .orElseThrow(() -> new NoSuchElementException("Unknown student " + studentId));
        List<Enrollment> rows = enrollments.findByStudentIdOrderBySemesterAscCourseCodeAsc(studentId);
        Map<String, Course> byCode = courses.findByCodeIn(rows.stream().map(Enrollment::getCourseCode).toList())
                .stream().collect(Collectors.toMap(Course::getCode, Function.identity()));

        List<String> passedCodes = new ArrayList<>();
        int credits = 0;
        int weighted = 0;
        int gradedCredits = 0;
        for (Enrollment e : rows) {
            Course c = byCode.get(e.getCourseCode());
            int cr = c == null ? 0 : c.getCredits();
            Integer gp = GRADE_POINTS.get(e.getGrade().toUpperCase());
            if (gp != null) {
                weighted += gp * cr;
                gradedCredits += cr;
            }
            if (e.isPassed()) {
                credits += cr;
                passedCodes.add(e.getCourseCode() + ":" + e.getGrade());
            }
        }
        BigDecimal cgpa = gradedCredits == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(weighted).divide(BigDecimal.valueOf(gradedCredits), 2, RoundingMode.HALF_UP);
        return new Transcript(s.getId(), s.getName(), s.getProgram(), s.getSemestersCompleted(),
                s.getSemestersCompleted() + 1, cgpa, credits, passedCodes);
    }

    public int nextSemester(String studentId) {
        return students.findById(studentId)
                .map(s -> s.getSemestersCompleted() + 1)
                .orElseThrow(() -> new NoSuchElementException("Unknown student " + studentId));
    }

    public Set<String> passedCourseCodes(String studentId) {
        return enrollments.findByStudentIdOrderBySemesterAscCourseCodeAsc(studentId).stream()
                .filter(Enrollment::isPassed)
                .map(Enrollment::getCourseCode)
                .collect(Collectors.toSet());
    }

    public List<CourseOffering> offerings(String studentId, int semester) {
        Set<String> passed = passedCourseCodes(studentId);
        List<Course> offered = courses.findBySemesterOrderByCourseTypeAscCodeAsc(semester);
        Map<String, List<String>> slots = timetable.findByCourseCodeIn(offered.stream().map(Course::getCode).toList())
                .stream()
                .sorted(Comparator.comparing((TimetableSlot t) -> TimeLimits.DAYS.indexOf(t.getDayOfWeek()))
                        .thenComparing(TimetableSlot::getStartHour))
                .collect(Collectors.groupingBy(TimetableSlot::getCourseCode, LinkedHashMap::new,
                        Collectors.mapping(TimetableSlot::label, Collectors.toList())));
        return offered.stream()
                .map(c -> {
                    List<String> missing = c.getPrerequisiteCodes().stream().filter(p -> !passed.contains(p)).toList();
                    boolean already = passed.contains(c.getCode());
                    String status = already ? ALREADY_PASSED : missing.isEmpty() ? ELIGIBLE : MISSING_PREREQUISITE;
                    return new CourseOffering(c.getCode(), c.getName(), c.getCredits(), c.getCourseType(),
                            c.getCategory(), slots.getOrDefault(c.getCode(), List.of()), already ? List.of() : missing, status);
                })
                .toList();
    }
}
