package edu.college.advisor.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import edu.college.advisor.entity.Course;
import edu.college.advisor.entity.TimetableSlot;
import edu.college.advisor.repository.CourseRepository;
import edu.college.advisor.repository.TimetableSlotRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class TimetableService {

    private static final List<String> DAYS = List.of("Mon", "Tue", "Wed", "Thu", "Fri");

    private final TimetableSlotRepository slots;
    private final CourseRepository courses;

    public TimetableService(TimetableSlotRepository slots, CourseRepository courses) {
        this.slots = slots;
        this.courses = courses;
    }

    /** slots are labels such as "Tue 10:00" */
    public record PlannedCourse(String code, String name, int credits, String type, List<String> slots) {}

    public record Clash(String slot, List<String> courses) {}

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public record ClashReport(List<PlannedCourse> courses, List<String> unknownCourses, int totalCredits,
                              List<Clash> clashes, boolean noClashes) {}

    public ClashReport check(List<String> requestedCodes) {
        List<String> codes = requestedCodes.stream().distinct().toList();
        Map<String, Course> found = courses.findByCodeIn(codes).stream()
                .collect(Collectors.toMap(Course::getCode, Function.identity()));
        List<String> unknown = codes.stream().filter(c -> !found.containsKey(c)).toList();

        Map<String, List<TimetableSlot>> slotsByCourse = slots.findByCourseCodeIn(found.keySet()).stream()
                .collect(Collectors.groupingBy(TimetableSlot::getCourseCode));

        List<PlannedCourse> planned = new ArrayList<>();
        // key "Tue|10" -> course labels meeting then
        Map<String, List<String>> occupancy = new TreeMap<>(Comparator
                .comparing((String k) -> DAYS.indexOf(k.split("\\|")[0]))
                .thenComparing(k -> Integer.parseInt(k.split("\\|")[1])));
        int credits = 0;
        for (String code : codes) {
            Course c = found.get(code);
            if (c == null) continue;
            credits += c.getCredits();
            List<TimetableSlot> cs = slotsByCourse.getOrDefault(code, List.of()).stream()
                    .sorted(Comparator.comparing((TimetableSlot s) -> DAYS.indexOf(s.getDayOfWeek()))
                            .thenComparing(TimetableSlot::getStartHour))
                    .toList();
            planned.add(new PlannedCourse(c.getCode(), c.getName(), c.getCredits(), c.getCourseType(),
                    cs.stream().map(TimetableSlot::label).toList()));
            for (TimetableSlot s : cs) {
                occupancy.computeIfAbsent(s.getDayOfWeek() + "|" + s.getStartHour(), k -> new ArrayList<>())
                        .add(c.getCode() + " " + c.getName());
            }
        }
        List<Clash> clashes = occupancy.entrySet().stream()
                .filter(e -> e.getValue().size() > 1)
                .map(e -> {
                    String[] k = e.getKey().split("\\|");
                    int hour = Integer.parseInt(k[1]);
                    return new Clash(k[0] + " " + (hour < 10 ? "0" : "") + hour + ":00", e.getValue());
                })
                .toList();
        return new ClashReport(planned, unknown, credits, clashes, clashes.isEmpty() && unknown.isEmpty());
    }
}
