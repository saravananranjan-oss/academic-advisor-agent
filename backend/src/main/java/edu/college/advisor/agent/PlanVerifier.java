package edu.college.advisor.agent;

import edu.college.advisor.service.AcademicRecordService;
import edu.college.advisor.service.AcademicRecordService.CourseOffering;
import edu.college.advisor.service.TimetableService;
import edu.college.advisor.service.TimetableService.ClashReport;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Self-check run by the backend (not the LLM) on every final plan before the student sees it.
 * It re-reads the same MySQL data the tools use, so the agent cannot hand over a plan that has a
 * clash, a missing prerequisite, or that was never checked by CheckTimetableClashTool.
 */
@Component
public class PlanVerifier {

    private static final Pattern FINAL_PLAN = Pattern.compile("final plan", Pattern.CASE_INSENSITIVE);
    private static final Pattern CODE = Pattern.compile("\\b[A-Z]{2}\\d{3}\\b");

    private final TimetableService timetable;
    private final AcademicRecordService records;

    public PlanVerifier(TimetableService timetable, AcademicRecordService records) {
        this.timetable = timetable;
        this.records = records;
    }

    public record Verdict(boolean hasPlan, List<String> planCodes, List<String> issues) {
        public boolean passed() {
            return hasPlan && issues.isEmpty();
        }
    }

    /**
     * @param answer           the model's final Markdown answer
     * @param lastCheckedCodes the course codes of the last CheckTimetableClashTool call (may be null)
     */
    public Verdict review(String studentId, String answer, Set<String> lastCheckedCodes) {
        if (answer == null) return new Verdict(false, List.of(), List.of());
        Matcher heading = FINAL_PLAN.matcher(answer);
        if (!heading.find()) return new Verdict(false, List.of(), List.of());   // not a plan (e.g. a refusal)

        // Codes listed after the "Final plan" heading, in order
        LinkedHashSet<String> codes = new LinkedHashSet<>();
        Matcher m = CODE.matcher(answer.substring(heading.end()));
        while (m.find()) codes.add(m.group());
        // Drop codes that only appear in prose, e.g. "after you pass MA301" when MA301 is not in the table
        List<String> tableCodes = codes.stream().filter(c -> inTableRow(answer, c)).toList();
        List<String> plan = tableCodes.isEmpty() ? List.copyOf(codes) : tableCodes;
        if (plan.isEmpty()) return new Verdict(false, List.of(), List.of());

        List<String> issues = new ArrayList<>();
        Map<String, CourseOffering> offered = records.offerings(studentId, records.nextSemester(studentId)).stream()
                .collect(Collectors.toMap(CourseOffering::code, Function.identity()));
        for (String code : plan) {
            CourseOffering o = offered.get(code);
            if (o == null) {
                issues.add(code + " is not offered next semester.");
            } else if (AcademicRecordService.MISSING_PREREQUISITE.equals(o.status())) {
                issues.add(code + " " + o.name() + " is in the plan but the student is missing "
                        + String.join(", ", o.missingPrerequisites()) + ".");
            } else if (AcademicRecordService.ALREADY_PASSED.equals(o.status())) {
                issues.add(code + " " + o.name() + " is already passed.");
            }
        }
        ClashReport report = timetable.check(plan);
        report.clashes().forEach(c -> issues.add("Timetable clash on " + c.slot() + ": " + String.join(" and ", c.courses()) + "."));
        if (report.totalCredits() > 24) {
            issues.add("Total credits are " + report.totalCredits() + ", above the limit of 24.");
        }
        if (lastCheckedCodes == null || !lastCheckedCodes.equals(new HashSet<>(plan))) {
            issues.add("The final plan " + plan + " is not the plan you last checked with CheckTimetableClashTool"
                    + (lastCheckedCodes == null ? "" : " " + new TreeSet<>(lastCheckedCodes)) + ".");
        }
        return new Verdict(true, plan, issues);
    }

    private static boolean inTableRow(String answer, String code) {
        return answer.lines().anyMatch(l -> l.trim().startsWith("|") && l.contains(code));
    }
}
