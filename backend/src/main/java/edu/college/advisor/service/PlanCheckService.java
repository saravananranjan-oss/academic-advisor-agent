package edu.college.advisor.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import edu.college.advisor.service.AcademicRecordService.CourseOffering;
import edu.college.advisor.service.TimetableService.ClashReport;
import edu.college.advisor.service.TimetableService.PlannedCourse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The rules of a valid plan, in plain code. Used by CheckTimetableClashTool (so the agent can test
 * a draft) and by PlanVerifier (the self-check of the final answer), so both apply the same rules:
 * offered next semester, prerequisites passed, not already passed, no clashes, inside the student's
 * time limits, at most 24 credits, and every eligible core subject included.
 */
@Service
@Transactional(readOnly = true)
public class PlanCheckService {

    public static final int MAX_CREDITS = 24;

    private final AcademicRecordService records;
    private final TimetableService timetable;

    public PlanCheckService(AcademicRecordService records, TimetableService timetable) {
        this.records = records;
        this.timetable = timetable;
    }

    public record TimeProblem(String course, String slot, String reason) {}

    public record MissingCore(String code, String name) {}

    /**
     * errors: rules the plan breaks (must be fixed). missingCore: eligible core subjects left out that
     * the student did not ask to drop (a problem). coreDroppedByStudent: core subjects the student asked
     * to leave out, now or earlier: allowed, but the answer must warn them.
     */
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public record PlanCheck(List<PlannedCourse> courses, int totalCredits, TimeLimits studentTimeLimits,
                            List<TimetableService.Clash> clashes, List<TimeProblem> outsideTimeLimits,
                            List<String> notAllowed, List<MissingCore> missingCore,
                            List<MissingCore> coreDroppedByStudent, List<String> unknownCourses,
                            List<String> askedForButNotInPlan, boolean noClashes, boolean ok) {

        /** Every eligible core subject the plan leaves out, for any reason. */
        public List<MissingCore> allMissingCore() {
            List<MissingCore> all = new ArrayList<>(missingCore);
            all.addAll(coreDroppedByStudent);
            return all;
        }

        /** Every rule broken, one sentence each. Missing core subjects are listed separately. */
        public List<String> errors() {
            List<String> e = new ArrayList<>();
            unknownCourses.forEach(c -> e.add(c + " is not a course in the college database."));
            e.addAll(notAllowed);
            clashes.forEach(c -> e.add("Timetable clash on " + c.slot() + ": " + String.join(" and ", c.courses()) + "."));
            outsideTimeLimits.forEach(t -> e.add(t.course() + " meets " + t.slot() + ", which " + t.reason() + "."));
            if (totalCredits > MAX_CREDITS) e.add("Total credits are " + totalCredits + ", above the limit of " + MAX_CREDITS + ".");
            return e;
        }
    }

    public PlanCheck check(String studentId, List<String> requestedCodes, TimeLimits limits) {
        return check(studentId, requestedCodes, limits, null, List.of());
    }

    /**
     * @param question    the student's question; subjects it names but the plan leaves out are listed
     * @param droppedCore core subjects the student chose to leave out in an earlier question (memory)
     */
    public PlanCheck check(String studentId, List<String> requestedCodes, TimeLimits limits, String question,
                           List<String> droppedCore) {
        List<String> codes = requestedCodes.stream().map(c -> c.trim().toUpperCase(Locale.ROOT)).distinct().toList();
        TimeLimits lim = limits == null ? TimeLimits.NONE : limits;
        ClashReport report = timetable.check(codes);

        Map<String, CourseOffering> offered = records.offerings(studentId, records.nextSemester(studentId)).stream()
                .collect(Collectors.toMap(CourseOffering::code, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        List<String> notAllowed = new ArrayList<>();
        for (PlannedCourse c : report.courses()) {
            CourseOffering o = offered.get(c.code());
            String label = c.code() + " " + c.name();
            if (o == null) {
                notAllowed.add(label + " is not offered next semester.");
            } else if (AcademicRecordService.MISSING_PREREQUISITE.equals(o.status())) {
                notAllowed.add(label + " needs " + String.join(", ", o.missingPrerequisites())
                        + ", which the student has not passed.");
            } else if (AcademicRecordService.ALREADY_PASSED.equals(o.status())) {
                notAllowed.add(label + " is already passed.");
            }
        }

        List<TimeProblem> outside = new ArrayList<>();
        for (PlannedCourse c : report.courses()) {
            for (String slot : c.slots()) {
                String why = lim.violation(slot.substring(0, 3), Integer.parseInt(slot.substring(4, 6)));
                if (why != null) outside.add(new TimeProblem(c.code() + " " + c.name(), slot, why));
            }
        }

        Set<String> planned = new HashSet<>(codes);
        List<MissingCore> missingCore = new ArrayList<>();
        List<MissingCore> droppedByStudent = new ArrayList<>();
        Set<String> dropped = new HashSet<>(droppedCore == null ? List.of() : droppedCore);
        offered.values().stream()
                .filter(o -> "CORE".equals(o.type()) && AcademicRecordService.ELIGIBLE.equals(o.status()))
                .filter(o -> !planned.contains(o.code()))
                .forEach(o -> {
                    boolean studentChose = dropped.contains(o.code())
                            || (question != null && mentions(question, o.code(), o.name()));
                    (studentChose ? droppedByStudent : missingCore).add(new MissingCore(o.code(), o.name()));
                });

        List<String> asked = question == null ? List.of() : offered.values().stream()
                .filter(o -> !planned.contains(o.code()) && mentions(question, o.code(), o.name()))
                .map(o -> o.code() + " " + o.name())
                .toList();

        boolean ok = report.unknownCourses().isEmpty() && notAllowed.isEmpty() && report.clashes().isEmpty()
                && outside.isEmpty() && report.totalCredits() <= MAX_CREDITS;
        return new PlanCheck(report.courses(), report.totalCredits(), lim, report.clashes(), outside, notAllowed,
                missingCore, droppedByStudent, report.unknownCourses(), asked, report.clashes().isEmpty(),
                ok && missingCore.isEmpty());
    }

    /** True if the text names the course by code or by full name, case ignored. */
    public static boolean mentions(String text, String code, String name) {
        String t = text.toLowerCase(Locale.ROOT);
        return t.contains(code.toLowerCase(Locale.ROOT)) || t.contains(name.toLowerCase(Locale.ROOT));
    }
}
