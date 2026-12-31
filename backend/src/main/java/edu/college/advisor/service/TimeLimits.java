package edu.college.advisor.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * When the student can attend. All fields are optional.
 *
 * @param latestEndHour     every class must end by this hour (24h). "No classes after 1 PM" = 13.
 * @param earliestStartHour no class may start before this hour. "Nothing before 10 AM" = 10.
 * @param daysOff           days with no classes, e.g. ["Fri"]
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record TimeLimits(Integer latestEndHour, Integer earliestStartHour, List<String> daysOff) {

    public static final List<String> DAYS = List.of("Mon", "Tue", "Wed", "Thu", "Fri");
    public static final TimeLimits NONE = new TimeLimits(null, null, List.of());

    public TimeLimits {
        daysOff = daysOff == null ? List.of() : List.copyOf(daysOff);
    }

    @JsonIgnore
    public boolean isEmpty() {
        return latestEndHour == null && earliestStartHour == null && daysOff.isEmpty();
    }

    /** The stricter of the two: both sets of limits must hold. */
    public TimeLimits and(TimeLimits other) {
        if (other == null || other.isEmpty()) return this;
        if (isEmpty()) return other;
        LinkedHashSet<String> days = new LinkedHashSet<>(daysOff);
        days.addAll(other.daysOff);
        return new TimeLimits(min(latestEndHour, other.latestEndHour), max(earliestStartHour, other.earliestStartHour),
                DAYS.stream().filter(days::contains).toList());
    }

    /** Why a one-hour class on {@code day} at {@code startHour} breaks these limits, or null if it is allowed. */
    public String violation(String day, int startHour) {
        if (daysOff.contains(day)) return "the student has no classes on " + day;
        if (latestEndHour != null && startHour + 1 > latestEndHour) {
            return "runs " + hour(startHour) + " to " + hour(startHour + 1) + ", after the student's limit of "
                    + hour(latestEndHour);
        }
        if (earliestStartHour != null && startHour < earliestStartHour) {
            return "starts at " + hour(startHour) + ", before the student's limit of " + hour(earliestStartHour);
        }
        return null;
    }

    /** e.g. "classes must end by 1 PM; no classes on Fri" */
    public String describe() {
        if (isEmpty()) return "none";
        List<String> parts = new ArrayList<>();
        if (latestEndHour != null) parts.add("classes must end by " + hour(latestEndHour));
        if (earliestStartHour != null) parts.add("no class may start before " + hour(earliestStartHour));
        if (!daysOff.isEmpty()) parts.add("no classes on " + String.join(", ", daysOff));
        return String.join("; ", parts);
    }

    static String hour(int h) {
        if (h == 0 || h == 24) return "12 AM";
        if (h == 12) return "12 PM";
        return h < 12 ? h + " AM" : (h - 12) + " PM";
    }

    private static Integer min(Integer a, Integer b) {
        if (a == null) return b;
        if (b == null) return a;
        return Math.min(a, b);
    }

    private static Integer max(Integer a, Integer b) {
        if (a == null) return b;
        if (b == null) return a;
        return Math.max(a, b);
    }
}
