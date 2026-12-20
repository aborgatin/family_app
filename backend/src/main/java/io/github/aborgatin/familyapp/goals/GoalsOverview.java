package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.lists.SeenItem;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * What other modules may read of a Member's «Цели и сферы» (an Assistant's reads, spec #167
 * "Tools"): their own rows only, and only while their Goals switch is on; while it is off every
 * read is {@code goals.disabled} (409). Progress, the Year marker and the Streak are computed as
 * the web app computes them (spec #167 "Java ports"). "Today" is the installation's day.
 */
public interface GoalsOverview {

  /** The {@code goals.disabled} code: the Member's Goals switch is off. */
  String DISABLED = "goals.disabled";

  /** The {@code progressKind} code of a Goal whose progress is a number («Число»). */
  String NUMBER_PROGRESS = "number";

  /**
   * The Member's Life areas, Goals of {@code year} (this year for {@code null}) with their
   * progress, and Habits.
   */
  Overview overview(UUID memberId, @Nullable Integer year);

  /**
   * The Member's Monthly review of {@code month}, or of the month the review screen opens on for
   * {@code null}: the previous month in days 1–7 while it has no Area rating, else the current one.
   */
  MonthReview review(UUID memberId, @Nullable YearMonth month);

  /** The Member's Life areas in their order, with Anchors. */
  List<Area> lifeAreas(UUID memberId);

  /**
   * The Member's Life area; another Member's, a deleted one or none is {@code goals.not_found}
   * ({@code params.lifeAreaId}).
   */
  Area lifeArea(UUID memberId, UUID lifeAreaId);

  /**
   * The Member's Goal, of any year, with its progress against the Year marker of its year; another
   * Member's, a deleted one or none is {@code goals.not_found}.
   */
  GoalSummary goal(UUID memberId, UUID goalId);

  /**
   * The Member's Habit, today; another Member's, a deleted one or none is {@code goals.not_found}.
   */
  HabitSummary habit(UUID memberId, UUID habitId);

  /** Whether the Member's Habit has a Check-in on {@code day}. */
  boolean checkedIn(UUID memberId, UUID habitId, LocalDate day);

  /**
   * {@code goals}: in the hub's order, by Life area ({@code lifeAreas}' order, none last), then by
   * Goal status (active, paused, achieved, dropped), then by creation. {@code habits} in the order
   * they were created.
   */
  record Overview(
      LocalDate today,
      int year,
      double yearMarker,
      List<Area> lifeAreas,
      List<GoalSummary> goals,
      List<HabitSummary> habits) {}

  /** A Life area with its Anchor. */
  record Area(UUID id, String name, @Nullable String anchor) {}

  /**
   * A Goal: {@code status} and {@code progressKind} are lower-case codes ({@code active}, {@code
   * from_habit}, …); {@code progress} {@code null} for a Goal of Progress kind None; {@code listId}
   * its Goal list ({@code null} without one) and {@code openSteps} the list's open items in the
   * List screen's order.
   */
  record GoalSummary(
      UUID id,
      String name,
      @Nullable String why,
      @Nullable UUID lifeAreaId,
      String status,
      String progressKind,
      @Nullable GoalProgress progress,
      @Nullable UUID listId,
      List<SeenItem> openSteps) {}

  /**
   * A Goal's progress: {@code value} of {@code target} (a Number Goal's current value, from {@code
   * start}, in {@code unit}; the Check-ins in the Goal's year of From habit's {@code habitId}; By
   * tasks' Done steps of all), {@code percent} 0–100, and whether it keeps pace with the Year
   * marker ({@code ahead}: percent at or past it).
   */
  record GoalProgress(
      double value,
      double target,
      @Nullable Double start,
      @Nullable String unit,
      @Nullable UUID habitId,
      double percent,
      boolean ahead) {}

  /**
   * A Habit: {@code period} {@code day}, {@code week} or {@code month}, its N times per period, the
   * Check-ins in the current period and its Streak; {@code stoppedPeriods} the days it was stopped,
   * oldest first, the last one open while it is stopped.
   */
  record HabitSummary(
      UUID id,
      String name,
      @Nullable UUID lifeAreaId,
      String period,
      int timesPerPeriod,
      boolean stopped,
      List<Stop> stoppedPeriods,
      int thisPeriod,
      int streak) {}

  /** A stopped period of a Habit, as written: {@code to} {@code null} while it lasts. */
  record Stop(String from, @Nullable String to) {}

  /**
   * A Monthly review: the Area ratings of the month in Life area order, what changed in it (the
   * Habits there were by its end with their Check-ins in it, one stopped all month with none left
   * out; the Goals achieved in it; the Goal list items Done in it), and the three answers.
   */
  record MonthReview(
      YearMonth month,
      List<Rating> ratings,
      List<HabitMonth> habits,
      List<Achieved> achieved,
      int stepsDone,
      @Nullable String worked,
      @Nullable String didnt,
      @Nullable String focus) {}

  /** A Life area's Area rating of the month and of the month before ({@code null}: none). */
  record Rating(Area lifeArea, int value, @Nullable Integer previous) {}

  /** A Habit's Check-ins in the month. */
  record HabitMonth(UUID id, String name, int checkIns) {}

  /** A Goal achieved in the month. */
  record Achieved(UUID id, String name, LocalDate achievedOn) {}
}
