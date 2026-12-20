package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.goals.GoalRowIds;
import io.github.aborgatin.familyapp.goals.GoalsOverview;
import io.github.aborgatin.familyapp.goals.GoalsSwitch;
import io.github.aborgatin.familyapp.goals.InstallationDay;
import io.github.aborgatin.familyapp.mcp.server.AssistantWrites.Target;
import io.github.aborgatin.familyapp.sync.Write;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Goals write tools (spec #167 "Tools" Write, "Ids for writes"): {@code check_in}, {@code
 * rate_month}, {@code set_goal_value} and {@code save_review_answers}; and, since #203, {@code
 * create_goal}, {@code update_goal}, {@code create_habit} and {@code update_habit}. Each call is
 * one {@code sync.Writes} push as the Member, through the calling Assistant, and one row of the
 * Assistant actions log, in one transaction under the {@link SyncLock}. A Check-in, an Area rating
 * and a Monthly review take the name-based id the phone gives them ({@link GoalRowIds}), so a write
 * from an Assistant and one from the phone for the same day or month are the same row. Every tool
 * is {@code goals.disabled} while the Member's Goals switch is off. Goals and Habits go through the
 * same sync rules as the app's own writes; Life areas are never created or changed here, and
 * nothing is deleted.
 */
@Component
class GoalWrites {

  /** How a Goal's progress is counted (GLOSSARY "Progress kind"), as the sync names it. */
  enum ProgressKind {
    NUMBER,
    FROM_HABIT,
    BY_TASKS,
    NONE
  }

  /** A Goal's status (GLOSSARY "Goal status"), as the sync names it. */
  enum Status {
    ACTIVE,
    PAUSED,
    ACHIEVED,
    DROPPED
  }

  /** A Habit's period, as the sync names it. */
  enum Period {
    DAY,
    WEEK,
    MONTH
  }

  /**
   * The name of a Goal list, as the web's {@code goalListWrite} gives it (the app never shows it: a
   * Goal list is shown under its Goal's name).
   */
  static final String GOAL_LIST_NAME = "Задачи";

  /**
   * Which of {@code start}, {@code target}, {@code unit}, {@code habitId} each Progress kind takes.
   */
  private static final Map<ProgressKind, List<String>> ARGUMENTS_BY_KIND =
      Map.of(
          ProgressKind.NUMBER, List.of("start", "target", "unit"),
          ProgressKind.FROM_HABIT, List.of("habitId", "target"),
          ProgressKind.BY_TASKS, List.of(),
          ProgressKind.NONE, List.of());

  private final GoalsOverview goals;
  private final GoalsSwitch goalsSwitch;
  private final AssistantWrites writes;
  private final GoalReads reads;
  private final AppUrls urls;
  private final Clock clock;

  GoalWrites(
      GoalsOverview goals,
      GoalsSwitch goalsSwitch,
      AssistantWrites writes,
      GoalReads reads,
      AppUrls urls,
      Clock clock) {
    this.goals = goals;
    this.goalsSwitch = goalsSwitch;
    this.writes = writes;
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
    UUID memberId = writes.lockedMember();
    GoalsOverview.HabitSummary habit = goals.habit(memberId, habitId);
    boolean alreadyCheckedIn = goals.checkedIn(memberId, habitId, day);
    UUID checkInId = GoalRowIds.checkIn(habitId, day);
    if (!alreadyCheckedIn) {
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
    answer.put("alreadyCheckedIn", alreadyCheckedIn);
    answer.put("habit", habitJson(habit, memberId));
    return answer;
  }

  /**
   * {@code rate_month(month, ratings[{lifeAreaId, value}])}: only the Life areas the Member named.
   * The month and the value are the app's rules ({@code area_rating.month_out_of_range}, {@code
   * area_rating.value_out_of_range}): the month just ended or the current one, with a day's leeway.
   */
  @Transactional
  Map<String, Object> rateMonth(ToolArguments arguments) {
    YearMonth month = arguments.requiredMonth("month");
    List<ToolArguments> ratings = arguments.objects("ratings", 50);
    UUID memberId = writes.lockedMember();
    List<Write> toWrite = new ArrayList<>();
    List<String> ratingPhrases = new ArrayList<>();
    for (ToolArguments rating : ratings) {
      UUID lifeAreaId = rating.requiredUuid("lifeAreaId");
      GoalsOverview.Area area = goals.lifeArea(memberId, lifeAreaId);
      Number value = rating.requiredNumber("value");
      toWrite.add(
          Write.upsert(
              "area_rating",
              GoalRowIds.areaRating(lifeAreaId, month),
              Map.of(
                  "lifeAreaId", lifeAreaId.toString(), "month", month.toString(), "value", value)));
      ratingPhrases.add(area.name() + " " + decimal(value));
    }
    writes.push(memberId, toWrite);
    writes.log(
        memberId,
        "rate_month",
        Summaries.rated(month, ratingPhrases),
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
    UUID memberId = writes.lockedMember();
    GoalsOverview.GoalSummary goal = goals.goal(memberId, goalId);
    if (!GoalsOverview.NUMBER_PROGRESS.equals(goal.progressKind())) {
      throw new ApiException(
          HttpStatus.CONFLICT, ToolErrors.GOAL_NOT_NUMBER, Map.of("goalId", goalId.toString()));
    }
    writes.push(memberId, List.of(Write.upsert("goal", goalId, Map.of("current", current))));
    String unit = goal.progress() == null ? null : goal.progress().unit();
    writes.log(
        memberId,
        "set_goal_value",
        Summaries.goalValue(goal.name(), decimal(current) + (unit == null ? "" : " " + unit)),
        Target.goal(goalId),
        urls.goal(goalId));
    return Map.of("goal", reads.goal(goals.goal(memberId, goalId), memberId));
  }

  /**
   * {@code save_review_answers(month, worked?, didnt?, focus?)}: only the answers the call carries
   * change, {@code null} clears one; the month is the app's rule, as for {@code rate_month}.
   */
  @Transactional
  Map<String, Object> saveReviewAnswers(ToolArguments arguments) {
    YearMonth month = arguments.requiredMonth("month");
    UUID memberId = writes.lockedMember();
    goalsSwitch.requireOn(memberId);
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

  /**
   * {@code create_goal(year, name, why?, lifeAreaId?, progressKind, start?, target?, unit?,
   * habitId?)}: the Goal, ACTIVE, and its Goal list in one push, as the web creates them, so a Goal
   * never exists without its list. A Goal of that year with the same name (trimmed, ignoring case)
   * is answered with {@code existing: true}, and nothing is written. The year, the numbers and the
   * Habit are the app's rules ({@code goal.year_out_of_range}, {@code goal.target_equals_start},
   * {@code goal.habit_required}).
   */
  @Transactional
  Map<String, Object> createGoal(ToolArguments arguments) {
    int year = arguments.requiredNumber("year", 1, 9999);
    String name = arguments.requiredText("name");
    ProgressKind kind = arguments.requiredChoice("progressKind", ProgressKind.values());
    Map<String, Object> fields = new HashMap<>();
    fields.put("year", year);
    fields.put("name", name);
    fields.put("status", "ACTIVE");
    fields.put("progressKind", kind.name());
    putIfGiven(fields, "why", arguments.optionalText("why"));
    putIfGiven(fields, "lifeAreaId", idText(arguments.uuid("lifeAreaId")));
    for (String kindArgument : List.of("start", "target", "unit", "habitId")) {
      if (arguments.has(kindArgument) && !ARGUMENTS_BY_KIND.get(kind).contains(kindArgument)) {
        throw ToolArguments.failed(kindArgument, FieldErrors.VALUE_INVALID, Map.of());
      }
    }
    switch (kind) {
      case NUMBER -> {
        Number start = arguments.requiredNumber("start");
        fields.put("start", start);
        fields.put("current", start);
        fields.put("target", arguments.requiredNumber("target"));
        putIfGiven(fields, "unit", arguments.optionalText("unit"));
      }
      case FROM_HABIT -> {
        putIfGiven(fields, "habitId", idText(arguments.uuid("habitId")));
        fields.put("target", arguments.requiredNumber("target"));
      }
      case BY_TASKS, NONE -> {
        // No numbers: By tasks counts the Goal list's steps.
      }
    }
    UUID memberId = writes.lockedMember();
    Optional<GoalsOverview.GoalSummary> existing =
        goals.overview(memberId, year).goals().stream()
            .filter(goal -> sameName(goal.name(), name))
            .findFirst();
    if (existing.isPresent()) {
      return created("goal", reads.goal(existing.get(), memberId), true);
    }
    UUID goalId = UUID.randomUUID();
    writes.push(
        memberId,
        List.of(
            Write.upsert("goal", goalId, fields),
            Write.upsert(
                "list",
                UUID.randomUUID(),
                Map.of(
                    "name",
                    GOAL_LIST_NAME,
                    "kind",
                    "TODO",
                    "visibility",
                    "PRIVATE",
                    "goalId",
                    goalId.toString()))));
    writes.log(
        memberId,
        "create_goal",
        Summaries.goalCreated(name, year),
        Target.goal(goalId),
        urls.goal(goalId));
    return created("goal", reads.goal(goals.goal(memberId, goalId), memberId), false);
  }

  /**
   * {@code update_goal(goalId, name?, why?, lifeAreaId?, status?, start?, target?, unit?)}: only
   * the fields the call carries change; {@code null} clears {@code why}, {@code unit} and {@code
   * lifeAreaId} («Без сферы»). Becoming ACHIEVED sets {@code achievedOn} to the app's today, as the
   * web does; leaving it clears it (the sync's rule). The numbers only on a Number Goal, else
   * {@code goal.not_number}. Neither the Progress kind nor the year changes here.
   */
  @Transactional
  Map<String, Object> updateGoal(ToolArguments arguments) {
    UUID goalId = arguments.requiredUuid("goalId");
    Map<String, Object> fields = new HashMap<>();
    if (arguments.has("name")) {
      fields.put("name", arguments.requiredText("name"));
    }
    if (arguments.has("why")) {
      fields.put("why", arguments.optionalText("why"));
    }
    if (arguments.has("lifeAreaId")) {
      fields.put("lifeAreaId", idText(arguments.uuid("lifeAreaId")));
    }
    Optional<Status> status = arguments.choice("status", Status.values());
    status.ifPresent(value -> fields.put("status", value.name()));
    boolean numbers = false;
    for (String number : List.of("start", "target")) {
      if (arguments.has(number)) {
        fields.put(number, arguments.requiredNumber(number));
        numbers = true;
      }
    }
    if (arguments.has("unit")) {
      fields.put("unit", arguments.optionalText("unit"));
      numbers = true;
    }
    UUID memberId = writes.lockedMember();
    GoalsOverview.GoalSummary goal = goals.goal(memberId, goalId);
    if (numbers && !GoalsOverview.NUMBER_PROGRESS.equals(goal.progressKind())) {
      throw new ApiException(
          HttpStatus.CONFLICT, ToolErrors.GOAL_NOT_NUMBER, Map.of("goalId", goalId.toString()));
    }
    boolean achieved =
        status.filter(Status.ACHIEVED::equals).isPresent()
            && !Status.ACHIEVED.name().equalsIgnoreCase(goal.status());
    if (achieved) {
      fields.put("achievedOn", today().toString());
    }
    if (!fields.isEmpty()) {
      writes.push(memberId, List.of(Write.upsert("goal", goalId, fields)));
      String name = (String) fields.getOrDefault("name", goal.name());
      writes.log(
          memberId,
          "update_goal",
          achieved ? Summaries.goalAchieved(name) : Summaries.goalChanged(name),
          Target.goal(goalId),
          urls.goal(goalId));
    }
    return Map.of("goal", reads.goal(goals.goal(memberId, goalId), memberId));
  }

  /**
   * {@code create_habit(name, period, timesPerPeriod, lifeAreaId?)}: created today, not stopped, as
   * the web creates one. A Habit of the Member with the same name (trimmed, ignoring case) is
   * answered with {@code existing: true}, and nothing is written. Times per period is the app's
   * rule ({@code habit.target_out_of_range}).
   */
  @Transactional
  Map<String, Object> createHabit(ToolArguments arguments) {
    String name = arguments.requiredText("name");
    Period period = arguments.requiredChoice("period", Period.values());
    Number times = arguments.requiredNumber("timesPerPeriod");
    UUID lifeAreaId = arguments.uuid("lifeAreaId");
    UUID memberId = writes.lockedMember();
    Optional<GoalsOverview.HabitSummary> existing =
        goals.overview(memberId, null).habits().stream()
            .filter(habit -> sameName(habit.name(), name))
            .findFirst();
    if (existing.isPresent()) {
      return created("habit", habitJson(existing.get(), memberId), true);
    }
    UUID habitId = UUID.randomUUID();
    Map<String, Object> fields = new HashMap<>();
    fields.put("name", name);
    fields.put("period", period.name());
    fields.put("timesPerPeriod", times);
    fields.put("stopped", false);
    fields.put("stoppedPeriods", List.of());
    fields.put("createdOn", today().toString());
    putIfGiven(fields, "lifeAreaId", idText(lifeAreaId));
    writes.push(memberId, List.of(Write.upsert("habit", habitId, fields)));
    writes.log(
        memberId,
        "create_habit",
        Summaries.habitCreated(name, period, times.intValue()),
        Target.habit(habitId),
        urls.habits());
    return created("habit", habitJson(goals.habit(memberId, habitId), memberId), false);
  }

  /**
   * {@code update_habit(habitId, name?, lifeAreaId?, stopped?)}: only the fields the call carries
   * change; {@code null} {@code lifeAreaId} moves it to «Без сферы». {@code stopped: true} opens a
   * stopped period today and {@code false} closes the open one today, as the web's «Остановить» and
   * «Возобновить» do; stopping a stopped Habit, or resuming a running one, changes nothing. The
   * period and times per period change only in the app.
   */
  @Transactional
  Map<String, Object> updateHabit(ToolArguments arguments) {
    UUID habitId = arguments.requiredUuid("habitId");
    Map<String, Object> fields = new HashMap<>();
    if (arguments.has("name")) {
      fields.put("name", arguments.requiredText("name"));
    }
    if (arguments.has("lifeAreaId")) {
      fields.put("lifeAreaId", idText(arguments.uuid("lifeAreaId")));
    }
    Boolean stop = arguments.has("stopped") ? arguments.flag("stopped", false) : null;
    UUID memberId = writes.lockedMember();
    GoalsOverview.HabitSummary habit = goals.habit(memberId, habitId);
    boolean stopChanges = stop != null && stop != habit.stopped();
    if (stopChanges) {
      String today = today().toString();
      List<Map<String, Object>> periods = new ArrayList<>();
      for (GoalsOverview.Stop period : habit.stoppedPeriods()) {
        periods.add(stopJson(period.from(), period.to() == null && !stop ? today : period.to()));
      }
      if (stop) {
        periods.add(stopJson(today, null));
      }
      fields.put("stopped", stop);
      fields.put("stoppedPeriods", periods);
    }
    if (!fields.isEmpty()) {
      writes.push(memberId, List.of(Write.upsert("habit", habitId, fields)));
      String name = (String) fields.getOrDefault("name", habit.name());
      writes.log(
          memberId,
          "update_habit",
          stopChanges ? Summaries.habitStopped(stop, name) : Summaries.habitChanged(name),
          Target.habit(habitId),
          urls.habits());
    }
    return Map.of("habit", habitJson(goals.habit(memberId, habitId), memberId));
  }

  /** A stopped period as the web writes it: {@code {from, to}}, {@code to} {@code null} open. */
  private static Map<String, Object> stopJson(String from, @Nullable String to) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("from", from);
    json.put("to", to);
    return json;
  }

  /** {@code {existing, <what>}}: the answer of a create tool. */
  private static Map<String, Object> created(
      String what, Map<String, Object> json, boolean existing) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("existing", existing);
    answer.put(what, json);
    return answer;
  }

  /** The Habit as {@code get_goals_overview} gives it, with its {@code url}. */
  private Map<String, Object> habitJson(GoalsOverview.HabitSummary habit, UUID memberId) {
    Map<String, Object> json = reads.habit(habit, memberId);
    json.put("url", urls.habits());
    return json;
  }

  /** Whether two names are the same, trimmed and ignoring case. */
  private static boolean sameName(String a, String b) {
    return a.trim().toLowerCase(Locale.ROOT).equals(b.trim().toLowerCase(Locale.ROOT));
  }

  private static void putIfGiven(Map<String, Object> fields, String name, @Nullable Object value) {
    if (value != null) {
      fields.put(name, value);
    }
  }

  @Nullable
  private static String idText(@Nullable UUID id) {
    return id == null ? null : id.toString();
  }

  private LocalDate today() {
    return InstallationDay.today(clock);
  }

  /** A number as the Member writes it: «84,5», «8». */
  private static String decimal(Number value) {
    return new BigDecimal(value.toString()).stripTrailingZeros().toPlainString().replace('.', ',');
  }
}
