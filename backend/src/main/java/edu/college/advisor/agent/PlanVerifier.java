package edu.college.advisor.agent;

import edu.college.advisor.service.PlanCheckService;
import edu.college.advisor.service.PlanCheckService.MissingCore;
import edu.college.advisor.service.PlanCheckService.PlanCheck;
import edu.college.advisor.service.TimeLimits;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Self-check run by the backend (not the LLM) on every final plan before the student sees it.
 * It applies the same rules as CheckTimetableClashTool (PlanCheckService) to the plan table in the
 * answer, with the student's saved time limits, so the agent cannot hand over a plan that has a
 * clash, a missing prerequisite, a class outside the student's hours, too many credits, a core
 * subject left out without a warning, or a requested subject dropped without saying why.
 */
@Component
public class PlanVerifier {

    private static final Pattern FINAL_PLAN = Pattern.compile("final plan", Pattern.CASE_INSENSITIVE);
    private static final Pattern CODE = Pattern.compile("\\b[A-Z]{2}\\d{3}\\b");
    private static final Pattern WARNING = Pattern.compile("warning", Pattern.CASE_INSENSITIVE);

    private final PlanCheckService planCheck;

    public PlanVerifier(PlanCheckService planCheck) {
        this.planCheck = planCheck;
    }

    /**
     * @param issues   rules broken: the plan goes back to the agent
     * @param warnings accepted, but the student must know (a core subject left out at their request)
     */
    public record Verdict(boolean hasPlan, List<String> planCodes, List<String> issues, List<String> warnings,
                          List<String> missingCoreCodes) {
        public boolean passed() {
            return hasPlan && issues.isEmpty();
        }

        public Verdict withIssue(String issue) {
            List<String> all = new ArrayList<>(issues);
            all.add(issue);
            return new Verdict(hasPlan, planCodes, List.copyOf(all), warnings, missingCoreCodes);
        }
    }

    /**
     * @param question the student's question: subjects it names that are not in the plan must be explained
     * @param answer   the model's final Markdown answer
     * @param limits   the student's time limits (saved memory, this question, and what the agent passed on)
     */
    public Verdict review(String studentId, String question, String answer, TimeLimits limits) {
        return review(studentId, question, answer, limits, List.of());
    }

    /** @param droppedCore core subjects the student chose to leave out earlier (memory) */
    public Verdict review(String studentId, String question, String answer, TimeLimits limits,
                          List<String> droppedCore) {
        if (answer == null) return none();
        Matcher heading = FINAL_PLAN.matcher(answer);
        if (!heading.find()) return none();   // not a plan (e.g. a refusal or a general question)

        // Codes listed after the "Final plan" heading, in order
        String planPart = answer.substring(heading.end());
        LinkedHashSet<String> codes = new LinkedHashSet<>();
        Matcher m = CODE.matcher(planPart);
        while (m.find()) codes.add(m.group());
        // Drop codes that only appear in prose, e.g. "after you pass MA301" when MA301 is not in the table
        List<String> tableCodes = codes.stream().filter(c -> inTableRow(planPart, c)).toList();
        List<String> plan = tableCodes.isEmpty() ? List.copyOf(codes) : tableCodes;
        if (plan.isEmpty()) return none();

        PlanCheck check = planCheck.check(studentId, plan, limits, question, droppedCore);
        List<String> issues = new ArrayList<>(check.errors());
        List<String> warnings = new ArrayList<>();
        // The answer without the rows of the final plan table: explanations and warnings live here,
        // in prose or in their own tables
        String outsideTable = answer.substring(0, heading.end()) + "\n"
                + planPart.lines().filter(l -> !l.trim().startsWith("|")).reduce("", (a, b) -> a + "\n" + b);
        boolean hasWarning = WARNING.matcher(outsideTable).find();
        for (MissingCore c : check.allMissingCore()) {
            boolean warned = hasWarning && (outsideTable.contains(c.code()) || outsideTable.contains(c.name()));
            if (warned) {
                warnings.add("Core subject " + c.code() + " " + c.name() + " is not in the plan. The student was warned.");
            } else {
                issues.add("Core subject " + c.code() + " " + c.name() + " is not in the plan and the answer does not"
                        + " warn the student. Every eligible core subject is required. Add it back, or, if the student"
                        + " asked to drop it, keep it out and warn them under \"### Warnings\".");
            }
        }
        // Every subject the student asked about that is left out must be explained, not silently dropped
        for (String course : check.askedForButNotInPlan()) {
            String code = course.substring(0, course.indexOf(' '));
            String name = course.substring(course.indexOf(' ') + 1);
            if (!PlanCheckService.mentions(outsideTable, code, name)) {
                issues.add("The student asked about " + course + ", but it is not in the plan"
                        + " and the answer does not say why. Explain it under \"### Problems found and how I fixed them\".");
            }
        }
        return new Verdict(true, plan, issues, warnings,
                check.allMissingCore().stream().map(MissingCore::code).toList());
    }

    private static Verdict none() {
        return new Verdict(false, List.of(), List.of(), List.of(), List.of());
    }

    private static boolean inTableRow(String text, String code) {
        return text.lines().anyMatch(l -> l.trim().startsWith("|") && l.contains(code));
    }
}
