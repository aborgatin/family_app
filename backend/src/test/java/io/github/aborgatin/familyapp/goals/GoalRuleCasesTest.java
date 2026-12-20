package io.github.aborgatin.familyapp.goals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The server's ports of Progress, the Year marker and the Streak (spec #167 "Java ports") against
 * the web's own case files, so both sides compute the same numbers.
 */
class GoalRuleCasesTest {

  static Stream<Arguments> yearMarker() {
    return RuleCases.of("yearMarker.json", "yearMarker");
  }

  @ParameterizedTest(name = "Year marker {0}")
  @MethodSource
  void yearMarker(String name, JsonNode c) {
    assertThat(YearMarker.percent(c.path("year").asInt(), RuleCases.day(c.path("today"))))
        .isCloseTo(c.path("percent").asDouble(), within(RuleCases.PRECISION));
  }

  static Stream<Arguments> numberProgress() {
    return RuleCases.of("progress.json", "number");
  }

  @ParameterizedTest(name = "Number progress {0}")
  @MethodSource
  void numberProgress(String name, JsonNode c) {
    assertThat(
            Progress.number(
                c.path("start").decimalValue(),
                c.path("target").decimalValue(),
                c.path("current").decimalValue()))
        .isCloseTo(c.path("percent").asDouble(), within(RuleCases.PRECISION));
  }

  static Stream<Arguments> stepsProgress() {
    return RuleCases.of("progress.json", "steps");
  }

  @ParameterizedTest(name = "By tasks progress {0}")
  @MethodSource
  void stepsProgress(String name, JsonNode c) {
    assertThat(Progress.steps(c.path("done").asInt(), c.path("all").asInt()))
        .isCloseTo(c.path("percent").asDouble(), within(RuleCases.PRECISION));
  }

  static Stream<Arguments> checkInsIn() {
    return RuleCases.of("progress.json", "checkInsIn");
  }

  @ParameterizedTest(name = "From habit count {0}")
  @MethodSource
  void checkInsIn(String name, JsonNode c) {
    assertThat(Progress.checkInsIn(c.path("year").asInt(), RuleCases.days(c.path("days"))))
        .isEqualTo(c.path("counted").asInt());
  }

  static Stream<Arguments> habitProgress() {
    return RuleCases.of("progress.json", "habit");
  }

  @ParameterizedTest(name = "From habit progress {0}")
  @MethodSource
  void habitProgress(String name, JsonNode c) {
    assertThat(Progress.habit(c.path("counted").asInt(), c.path("target").asInt()))
        .isCloseTo(c.path("percent").asDouble(), within(RuleCases.PRECISION));
  }

  static Stream<Arguments> streak() {
    return RuleCases.of("streak.json", "streak");
  }

  @ParameterizedTest(name = "Streak {0}")
  @MethodSource
  void streak(String name, JsonNode c) {
    JsonNode habit = c.path("habit");
    List<Habit.StoppedPeriod> stopped = new ArrayList<>();
    habit
        .path("stoppedPeriods")
        .forEach(
            period ->
                stopped.add(
                    new Habit.StoppedPeriod(
                        period.path("from").asText(),
                        period.path("to").isNull() ? null : period.path("to").asText())));
    Streak.Rule rule =
        new Streak.Rule(
            Habit.Period.valueOf(habit.path("period").asText()),
            habit.path("timesPerPeriod").asInt(),
            RuleCases.day(habit.path("createdOn")),
            stopped);

    assertThat(Streak.of(rule, RuleCases.days(c.path("checkIns")), RuleCases.day(c.path("today"))))
        .isEqualTo(c.path("streak").asInt());
  }

  static Stream<Arguments> thisPeriod() {
    return RuleCases.of("streak.json", "thisPeriod");
  }

  @ParameterizedTest(name = "This period {0}")
  @MethodSource
  void thisPeriod(String name, JsonNode c) {
    assertThat(
            Streak.thisPeriod(
                Habit.Period.valueOf(c.path("period").asText()),
                RuleCases.days(c.path("checkIns")),
                RuleCases.day(c.path("today"))))
        .isEqualTo(c.path("count").asInt());
  }
}
