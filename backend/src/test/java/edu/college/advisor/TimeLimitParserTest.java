package edu.college.advisor;

import edu.college.advisor.service.TimeLimitParser;
import edu.college.advisor.service.TimeLimits;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TimeLimitParserTest {

    private static TimeLimits parse(String s) {
        return TimeLimitParser.parse(s).limits();
    }

    @Test
    void readsTheReviewersSentence() {
        assertThat(parse("I cannot come for classes after 1 PM")).isEqualTo(new TimeLimits(13, null, List.of()));
    }

    @Test
    void readsOtherCommonPhrasings() {
        assertThat(parse("I can't attend after 2").latestEndHour()).isEqualTo(14);
        assertThat(parse("No classes after 12:00 please").latestEndHour()).isEqualTo(12);
        assertThat(parse("I only want mornings").latestEndHour()).isEqualTo(13);
        assertThat(parse("I am not available before 10 am").earliestStartHour()).isEqualTo(10);
        assertThat(parse("I am not free on Fridays").daysOff()).containsExactly("Fri");
    }

    @Test
    void ignoresSentencesWithoutALimit() {
        assertThat(parse("Plan my semester 5 subjects with Machine Learning").isEmpty()).isTrue();
        assertThat(parse("I cannot take more than 3 electives after 2 subjects").isEmpty()).isTrue();
        assertThat(parse("I can't come after 1 PM on Monday").daysOff()).isEmpty();
        assertThat(parse("Remove Theory of Computation").isEmpty()).isTrue();
    }

    @Test
    void anyTimeClearsTheLimits() {
        assertThat(TimeLimitParser.parse("Now I can come any time").clear()).isTrue();
    }

    @Test
    void checksASlotAgainstTheLimits() {
        TimeLimits lim = new TimeLimits(13, 10, List.of("Fri"));
        assertThat(lim.violation("Mon", 12)).isNull();             // 12-1 PM is fine
        assertThat(lim.violation("Mon", 14)).contains("2 PM");
        assertThat(lim.violation("Mon", 9)).contains("9 AM");
        assertThat(lim.violation("Fri", 11)).contains("Fri");
        assertThat(lim.describe()).isEqualTo("classes must end by 1 PM; no class may start before 10 AM; no classes on Fri");
    }
}
