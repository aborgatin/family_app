package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.goals.GoalRowIds;
import io.github.aborgatin.familyapp.goals.GoalsOverview;
import io.github.aborgatin.familyapp.goals.GoalsSwitch;
import io.github.aborgatin.familyapp.mcp.server.AssistantWrites.Target;
import io.github.aborgatin.familyapp.sync.SyncLock;
import io.github.aborgatin.familyapp.sync.Write;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Goals write tools (spec #167 "Tools" Write, "Ids for writes"): {@code check_in}, {@code
 * rate_month}, {@code set_goal_value} and {@code save_review_answers}. Each call is one {@code
 * sync.Writes} push as the Member, through the calling Assistant, and one row of the Assistant
 * actions log, in one transaction under the {@link SyncLock}. A Check-in, an Area rating and a
 * Monthly review take the name-based id the phone gives them ({@link GoalRowIds}), so a write from
 * an Assistant and one from the phone for the same day or month are the same row. Every tool is
 * {@code goals.disabled} while the Member's Goals switch is off. Goals, Habits and Life areas are
 * never created or changed here, only a Number Goal's current value.
 */
@Component
class GoalWrites {

  /** {@code set_goal_value} of a Goal whose Progress kind is not Number. */
  static final String GOAL_NOT_NUMBER = "goal.not_number";

  /** A month other than the current one or the one just ended: the app's own code. */
  static final String MONTH_OUT_OF_RANGE = "area_rating.month_out_of_range";

  /** A Check-in of a day the app doesn't take: the {@code check_in} table's own code. */
  static final String DAY_OUT_OF_RANGE = "check_in.day_out_of_range";

  private static final String NUMBER = "number";

  private final Members members;
  private final GoalsOverview goals;
  private final GoalsSwitch goalsSwitch;
  private final AssistantWrites writes;
  private final SyncLock lock;
  private final GoalReads reads;
  private final AppUrls urls;
  private final Clock clock;

  GoalWrites(
      Members members,
      GoalsOverview goals,
      GoalsSwitch goalsSwitch,
      AssistantWrites writes,
      SyncLock lock,
      GoalReads reads,
      AppUrls urls,
      Clock clock) {
    this.members = members;
    this.goals = goals;
    this.goalsSwitch = goalsSwitch;
    this.writes = writes;
    this.lock = lock;
    this.reads = reads;
    this.urls = urls;
    this.clock = clock;
  }

  /**
   * {@code check_in(habitId, day?=today)}: a day already checked in writes nothing and answers
   * {@code alreadyCheckedIn: true}. A day the app doesn't take (after tomorrow) is {@code
   * check_in.day_out_of_range}. There is no un-check-in.
   */
  @Transactional
  Map<String, Object> checkIn(ToolArguments arguments) {
    UUID habitId = arguments.requiredUuid("habitId");
    LocalDate day = arguments.day("day").orElseGet(this::today);
    UUID memberId = members.current().id();
    lock.lock();
    GoalsOverview.HabitSummary habit = goals.habit(memberId, habitId);
    boolean already = goals.checkedIn(memberId, habitId, day);
    UUID checkInId = GoalRowIds.checkIn(habitId, day);
    if (!already) {
      writes.push(
          memberId,
          List.of(
              Write.upsert(
                  "check_in",
                  checkInId,
                  Map.of("habitId", habitId.toString(), "day", day.toString()))));
      writes.log(
          memberId,
          "check_in",
          Summaries.checkedIn(habit.name(), day),
          Target.habit(habitId),
          urls.habits());
      habit = goals.habit(memberId, habitId);
    }
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("checkIn", Map.of("id", checkInId.toString(), "day", day.toString()));
    answer.put("alreadyCheckedIn", already);
    Map<String, Object> habitJson = new LinkedHashMap<>();
    habitJson.put("id", habit.id().toString());
    habitJson.put("name", habit.name());
    habitJson.put("period", habit.period());
    habitJson.put("timesPerPeriod", habit.timesPerPeriod());
    habitJson.put("thisPeriod", habit.thisPeriod());
    habitJson.put("streak", habit.streak());
    habitJson.put("url", urls.habits());
    answer.put("habit", habitJson);
    return answer;
  }

  /**
   * {@code rate_month(month, ratings[{lifeAreaId, value}])}: only the Life areas the Member named,
   * of the month just ended or the current one; a value outside 1–10 is the app's {@code
   * area_rating.value_out_of_range}.
   */
  @Transactional
  Map<String, Object> rateMonth(ToolArguments arguments) {
    YearMonth month = reviewable(arguments.requiredMonth("month"));
    List<ToolArguments> ratings = arguments.objects("ratings", 50);
    UUID memberId = members.current().id();
    lock.lock();
    Map<UUID, GoalsOverview.Area> areas = new HashMap<>();
    goals.lifeAreas(memberId).forEach(area -> areas.put(area.id(), area));
    List<Write> toWrite = new ArrayList<>();
    List<String> said = new ArrayList<>();
    for (ToolArguments rating : ratings) {
      UUID lifeAreaId = rating.requiredUuid("lifeAreaId");
      GoalsOverview.Area area = areas.get(lifeAreaId);
      if (area == null) {
        throw new ApiException(
            HttpStatus.NOT_FOUND, "goals.not_found", Map.of("lifeAreaId", lifeAreaId.toString()));
      }
      Number value = rating.requiredNumber("value");
      toWrite.add(
          Write.upsert(
              "area_rating",
              GoalRowIds.areaRating(lifeAreaId, month),
              Map.of(
                  "lifeAreaId", lifeAreaId.toString(), "month", month.toString(), "value", value)));
      said.add(area.name() + " " + decimal(value));
    }
    writes.push(memberId, toWrite);
    writes.log(
        memberId,
        "rate_month",
        Summaries.rated(month, said),
        Target.month(month),
        urls.review(month));
    return reads.review(memberId, month);
  }

  /**
   * {@code set_goal_value(goalId, current)}: a Number Goal's current value; any other Goal is
   * {@code goal.not_number}.
   */
  @Transactional
  Map<String, Object> setGoalValue(ToolArguments arguments) {
    UUID goalId = arguments.requiredUuid("goalId");
    Number current = arguments.requiredNumber("current");
    UUID memberId = members.current().id();
    lock.lock();
    GoalsOverview.GoalSummary goal = goals.goal(memberId, goalId);
    if (!NUMBER.equals(goal.progressKind())) {
      throw new ApiException(
          HttpStatus.CONFLICT, GOAL_NOT_NUMBER, Map.of("goalId", goalId.toString()));
    }
    writes.push(memberId, List.of(Write.upsert("goal", goalId, Map.of("current", current))));
    String unit = goal.progress() == null ? null : goal.progress().unit();
    writes.log(
        memberId,
        "set_goal_value",
        Summaries.goalValue(goal.name(), decimal(current) + (unit == null ? "" : " " + unit)),
        Target.goal(goalId),
        urls.goal(goalId));
    return Map.of("goal", reads.numberGoal(goals.goal(memberId, goalId), memberId));
  }

  /**
   * {@code save_review_answers(month, worked?, didnt?, focus?)}: only the answers the call carries
   * change, {@code null} clears one; the month just ended or the current one.
   */
  @Transactional
  Map<String, Object> saveReviewAnswers(ToolArguments arguments) {
    YearMonth month = reviewable(arguments.requiredMonth("month"));
    UUID memberId = members.current().id();
    if (!goalsSwitch.isOn(memberId)) {
      throw new ApiException(HttpStatus.CONFLICT, GoalsOverview.DISABLED, Map.of());
    }
    lock.lock();
    Map<String, Object> fields = new HashMap<>();
    fields.put("month", month.toString());
    for (String answer : List.of("worked", "didnt", "focus")) {
      if (arguments.has(answer)) {
        fields.put(answer, arguments.raw(answer));
      }
    }
    writes.push(
        memberId,
        List.of(Write.upsert("monthly_review", GoalRowIds.monthlyReview(memberId, month), fields)));
    writes.log(
        memberId,
        "save_review_answers",
        Summaries.reviewAnswers(month),
        Target.month(month),
        urls.review(month));
    return reads.review(memberId, month);
  }

  /** The month just ended or the current one, by the installation's day; else the app's code. */
  private YearMonth reviewable(YearMonth month) {
    YearMonth current = YearMonth.from(today());
    if (!month.equals(current) && !month.equals(current.minusMonths(1))) {
      throw new ApiException(HttpStatus.BAD_REQUEST, MONTH_OUT_OF_RANGE, Map.of());
    }
    return month;
  }

  private LocalDate today() {
    return LocalDate.ofInstant(clock.instant(), ZoneId.systemDefault());
  }

  /** A number as the Member writes it: «84,5», «8». */
  private static String decimal(Number value) {
    return new BigDecimal(value.toString()).stripTrailingZeros().toPlainString().replace('.', ',');
  }
}
