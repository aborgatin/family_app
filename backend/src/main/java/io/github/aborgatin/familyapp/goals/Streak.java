package io.github.aborgatin.familyapp.goals;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Collection;
import java.util.List;

/**
 * The Streak (GLOSSARY) and a Habit's Check-ins in the current period. The server's port of the
 * web's {@code streak} and {@code checkInsThisPeriod} ({@code
 * web/src/features/goals/habitRules.ts}, spec #167 "Java ports"); both run {@code
 * web/src/features/goals/cases/streak.json}. Weeks start on Monday, months are calendar months.
 */
final class Streak {

  private Streak() {}

  /** What the Streak reads of a Habit. */
  record Rule(
      Habit.Period period,
      int timesPerPeriod,
      LocalDate createdOn,
      List<Habit.StoppedPeriod> stoppedPeriods) {}

  /** The first and last day of a period. */
  private record Span(LocalDate first, LocalDate last) {

    static Span around(Habit.Period period, LocalDate day) {
      return switch (period) {
        case DAY -> new Span(day, day);
        case WEEK -> {
          LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
          yield new Span(monday, monday.plusDays(6));
        }
        case MONTH ->
            new Span(
                day.with(TemporalAdjusters.firstDayOfMonth()),
                day.with(TemporalAdjusters.lastDayOfMonth()));
      };
    }

    long count(Collection<LocalDate> checkIns) {
      return checkIns.stream().filter(day -> !day.isBefore(first) && !day.isAfter(last)).count();
    }
  }

  /**
   * How many periods in a row, newest first, the Habit was done its N times. The current period
   * counts once it is done, and is otherwise skipped without breaking it; a period the Habit was
   * stopped in on any day counts neither way; the first period (of the earliest Check-in or of the
   * creation, whichever is earlier) counts only if it was done, and nothing before it is looked at.
   */
  static int of(Rule rule, Collection<LocalDate> checkIns, LocalDate today) {
    LocalDate earliest = rule.createdOn();
    for (LocalDate day : checkIns) {
      if (day.isBefore(earliest)) {
        earliest = day;
      }
    }
    LocalDate start = Span.around(rule.period(), earliest).first();
    Span span = Span.around(rule.period(), today);
    LocalDate current = span.first();
    int count = 0;
    while (!span.last().isBefore(start)) {
      boolean done = span.count(checkIns) >= rule.timesPerPeriod();
      if (!stoppedIn(rule, span, today)) {
        if (done) {
          count += 1;
        } else if (!span.first().equals(current)) {
          break;
        }
      }
      span = Span.around(rule.period(), span.first().minusDays(1));
    }
    return count;
  }

  /** How many Check-ins fall in the period {@code today} is in. */
  static int thisPeriod(Habit.Period period, Collection<LocalDate> checkIns, LocalDate today) {
    return (int) Span.around(period, today).count(checkIns);
  }

  /** Whether the Habit was stopped on any day of the span (a stop still lasting: till today). */
  private static boolean stoppedIn(Rule rule, Span span, LocalDate today) {
    return rule.stoppedPeriods().stream()
        .anyMatch(
            stop ->
                !LocalDate.parse(stop.from()).isAfter(span.last())
                    && !(stop.to() == null ? today : LocalDate.parse(stop.to()))
                        .isBefore(span.first()));
  }
}
