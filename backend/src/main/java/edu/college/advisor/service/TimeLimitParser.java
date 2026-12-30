package edu.college.advisor.service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads time limits from the student's own message in plain code, so the self-check knows them
 * even if the LLM forgets to pass them on. Catches common phrasings such as "I cannot come for
 * classes after 1 PM", "no classes before 10 am", "only mornings", "I am not free on Friday".
 * The agent can also pass limits it understood to CheckTimetableClashTool; both are applied.
 */
public final class TimeLimitParser {

    private TimeLimitParser() {}

    /** limits found in the message; {@code clear} = the student said the earlier limits no longer apply */
    public record Result(TimeLimits limits, boolean clear) {
        public boolean found() {
            return clear || !limits.isEmpty();
        }
    }

    private static final String NEGATIVE =
            "(?:can ?not|can't|cant|cannot|unable|not (?:able|free|available)|no (?:class(?:es)?|lectures?)|busy|won't|don't want|do not want|avoid|i work|have work)";
    private static final String TIME = "(\\d{1,2})(?!\\d)(?:[:.](\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?|o'?clock|hrs)?"
            + "(?!\\s*(?:subjects?|courses?|credits?|semesters?|years?|days?|weeks?|electives?)\\b)";
    private static final Pattern AFTER = Pattern.compile(NEGATIVE + "[^.!?\\n]*?\\b(?:after|past|beyond)\\s+" + TIME,
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BEFORE = Pattern.compile(NEGATIVE + "[^.!?\\n]*?\\bbefore\\s+" + TIME,
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MORNINGS = Pattern.compile(
            "\\b(?:(?:only|just)\\b[^.!?\\n]{0,20}?\\bmornings?|mornings? only|no (?:classes in the )?afternoons?|not (?:free |available )?in the afternoons?)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CLEAR = Pattern.compile(
            "\\b(?:any ?time|no (?:time )?(?:limit|restriction)s?|remove (?:the|my) (?:time )?(?:limit|restriction)s?|free all day|i can come (?:at )?any)\\b",
            Pattern.CASE_INSENSITIVE);
    // "not free on Friday", "can't come on Fridays" (no time in between, so "after 1 PM on Monday" is not a day off)
    private static final Pattern DAY_OFF = Pattern.compile(NEGATIVE
            + "[^.!?\\n\\d]{0,40}?\\bon\\s+(monday|tuesday|wednesday|thursday|friday|mon|tue|wed|thu|fri)s?\\b",
            Pattern.CASE_INSENSITIVE);

    public static Result parse(String message) {
        if (message == null || message.isBlank()) return new Result(TimeLimits.NONE, false);
        Integer latestEnd = null;
        Integer earliestStart = null;
        Matcher after = AFTER.matcher(message);
        while (after.find()) {
            Integer h = toHour(after.group(1), after.group(2), after.group(3), true);
            if (h != null) latestEnd = latestEnd == null ? h : Math.min(latestEnd, h);
        }
        Matcher before = BEFORE.matcher(message);
        while (before.find()) {
            Integer h = toHour(before.group(1), before.group(2), before.group(3), false);
            if (h != null) earliestStart = earliestStart == null ? h : Math.max(earliestStart, h);
        }
        if (MORNINGS.matcher(message).find()) {
            latestEnd = latestEnd == null ? 13 : Math.min(latestEnd, 13);
        }
        Set<String> days = new LinkedHashSet<>();
        Matcher d = DAY_OFF.matcher(message);
        while (d.find()) {
            String day = d.group(1).substring(0, 3).toLowerCase(Locale.ROOT);
            days.add(Character.toUpperCase(day.charAt(0)) + day.substring(1));
        }
        List<String> daysOff = TimeLimits.DAYS.stream().filter(days::contains).toList();
        boolean clear = latestEnd == null && earliestStart == null && daysOff.isEmpty()
                && CLEAR.matcher(message).find();
        return new Result(new TimeLimits(latestEnd, earliestStart, daysOff), clear);
    }

    /**
     * "1 PM" -> 13. Without AM/PM, college hours are assumed: 1-7 means PM, 8-12 means AM/noon.
     * A time with minutes ("1:30 PM") rounds to the hour that keeps the student safe.
     */
    private static Integer toHour(String h, String min, String suffix, boolean isEndLimit) {
        int hour = Integer.parseInt(h);
        if (hour > 23) return null;
        String s = suffix == null ? "" : suffix.toLowerCase(Locale.ROOT).replace(".", "");
        if (s.startsWith("pm") && hour < 12) hour += 12;
        else if (s.startsWith("am") && hour == 12) hour = 0;
        else if (!s.startsWith("am") && !s.startsWith("pm") && hour >= 1 && hour <= 7) hour += 12;
        boolean hasMinutes = min != null && Integer.parseInt(min) > 0;
        if (hasMinutes && !isEndLimit) hour += 1;   // "nothing before 9:30" -> first class at 10
        return hour;
    }
}
