package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.goals.GoalsOverview;
import io.github.aborgatin.familyapp.goals.GoalsSwitch;
import io.github.aborgatin.familyapp.goals.ProgressKind;
import io.github.aborgatin.familyapp.lists.SeenItem;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The Goals read tools (spec #167 "Tools" Read): {@code get_goals_overview} and {@code
 * get_month_review}, through {@code goals.GoalsOverview}, which answers {@code goals.disabled}
 * while the Member's Goals switch is off, before the arguments are checked. Goal statuses, Progress
 * kinds and Habit periods are lower-case codes ({@code active}, {@code from_habit}, {@code week});
 * percentages are rounded to one decimal; {@code pace} is {@code ahead} or {@code behind} the Year
 * marker.
 */
@Component
class GoalReads {

  private final Members members;
  private final GoalsOverview goals;
  private final GoalsSwitch goalsSwitch;
  private final AppUrls urls;

  GoalReads(Members members, GoalsOverview goals, GoalsSwitch goalsSwitch, AppUrls urls) {
    this.members = members;
    this.goals = goals;
    this.goalsSwitch = goalsSwitch;
    this.urls = urls;
  }

  /** {@code get_goals_overview(year?=current)}. */
  Map<String, Object> overview(ToolArguments arguments) {
    UUID memberId = memberWithGoals();
    GoalsOverview.Overview overview =
        goals.overview(memberId, arguments.number("year", 2000, 2100).orElse(null));
    Map<UUID, GoalsOverview.Area> areas = byId(overview.lifeAreas());
    Map<UUID, String> habitNames = new HashMap<>();
    overview.habits().forEach(habit -> habitNames.put(habit.id(), habit.name()));
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("year", overview.year());
    answer.put("today", overview.today().toString());
    answer.put("yearMarker", rounded(overview.yearMarker()));
    answer.put(
        "lifeAreas",
        overview.lifeAreas().stream()
            .map(
                area -> {
                  Map<String, Object> json = area(area);
                  json.put("anchor", area.anchor());
                  return json;
                })
            .toList());
    answer.put(
        "goals", overview.goals().stream().map(goal -> goal(goal, areas, habitNames)).toList());
    answer.put("habits", overview.habits().stream().map(habit -> habit(habit, areas)).toList());
    return answer;
  }

  /**
   * The Member's Habit as {@code get_goals_overview} gives it, for the answers of the Habit write
   * tools.
   */
  Map<String, Object> habit(GoalsOverview.HabitSummary habit, UUID memberId) {
    return habit(habit, byId(goals.lifeAreas(memberId)));
  }

  /** {@code get_month_review(month?)}. */
  Map<String, Object> monthReview(ToolArguments arguments) {
    UUID memberId = memberWithGoals();
    return review(memberId, arguments.month("month").orElse(null));
  }

  /** The calling Member; {@code goals.disabled} while their Goals switch is off. */
  private UUID memberWithGoals() {
    UUID memberId = members.current().id();
    goalsSwitch.requireOn(memberId);
    return memberId;
  }

  /**
   * The Member's Goal as {@code get_goals_overview} gives it, for the answers of the Goals write
   * tools.
   */
  Map<String, Object> goal(GoalsOverview.GoalSummary goal, UUID memberId) {
    UUID habitId = goal.progress() == null ? null : goal.progress().habitId();
    Map<UUID, String> habitNames =
        habitId == null ? Map.of() : Map.of(habitId, goals.habit(memberId, habitId).name());
    return goal(goal, byId(goals.lifeAreas(memberId)), habitNames);
  }

  /** The Member's Monthly review of the month as {@code get_month_review} gives it. */
  Map<String, Object> review(UUID memberId, @Nullable YearMonth month) {
    GoalsOverview.MonthReview review = goals.review(memberId, month);
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("month", review.month().toString());
    answer.put(
        "ratings",
        review.ratings().stream()
            .map(
                rating -> {
                  Map<String, Object> json = new LinkedHashMap<>();
                  json.put("lifeArea", area(rating.lifeArea()));
                  json.put("value", rating.value());
                  json.put("previous", rating.previous());
                  json.put(
                      "change",
                      rating.previous() == null ? null : rating.value() - rating.previous());
                  return json;
                })
            .toList());
    answer.put(
        "habits",
        review.habits().stream()
            .map(
                habit ->
                    Map.<String, Object>of(
                        "id", habit.id().toString(),
                        "name", habit.name(),
                        "checkIns", habit.checkIns()))
            .toList());
    answer.put(
        "achieved",
        review.achieved().stream()
            .map(
                goal ->
                    Map.<String, Object>of(
                        "id", goal.id().toString(),
                        "name", goal.name(),
                        "achievedOn", goal.achievedOn().toString(),
                        "url", urls.goal(goal.id())))
            .toList());
    answer.put("stepsDone", review.stepsDone());
    Map<String, Object> answers = new LinkedHashMap<>();
    answers.put("worked", review.worked());
    answers.put("didnt", review.didnt());
    answers.put("focus", review.focus());
    answer.put("answers", answers);
    answer.put("url", urls.review(review.month()));
    return answer;
  }

  private Map<String, Object> goal(
      GoalsOverview.GoalSummary goal,
      Map<UUID, GoalsOverview.Area> areas,
      Map<UUID, String> habitNames) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("id", goal.id().toString());
    json.put("name", goal.name());
    json.put("why", goal.why());
    json.put("lifeArea", areaOf(goal.lifeAreaId(), areas));
    json.put("status", goal.status().code());
    json.put("progressKind", goal.progressKind().code());
    json.put("progress", progress(goal.progressKind(), goal.progress(), habitNames));
    json.put("listId", goal.listId() == null ? null : goal.listId().toString());
    json.put("openSteps", goal.openSteps().stream().map(this::step).toList());
    json.put("url", urls.goal(goal.id()));
    return json;
  }

  @Nullable
  private static Map<String, Object> progress(
      ProgressKind progressKind,
      @Nullable GoalsOverview.GoalProgress progress,
      Map<UUID, String> habitNames) {
    if (progress == null) {
      return null;
    }
    Map<String, Object> json = new LinkedHashMap<>();
    boolean number = progressKind == ProgressKind.NUMBER;
    if (number) {
      json.put("start", progress.start());
    }
    json.put("value", progress.value());
    json.put("target", progress.target());
    if (number) {
      json.put("unit", progress.unit());
    }
    if (progress.habitId() != null) {
      json.put(
          "habit",
          Map.of(
              "id",
              progress.habitId().toString(),
              "name",
              habitNames.getOrDefault(progress.habitId(), "")));
    }
    json.put("percent", rounded(progress.percent()));
    json.put("pace", progress.ahead() ? "ahead" : "behind");
    return json;
  }

  private Map<String, Object> step(SeenItem item) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("id", item.id().toString());
    json.put("name", item.name());
    json.put("dueDate", item.dueDate() == null ? null : item.dueDate().toString());
    json.put("url", urls.item(item.listId(), item.id()));
    return json;
  }

  private static Map<String, Object> habit(
      GoalsOverview.HabitSummary habit, Map<UUID, GoalsOverview.Area> areas) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("id", habit.id().toString());
    json.put("name", habit.name());
    json.put("lifeArea", areaOf(habit.lifeAreaId(), areas));
    json.put("period", habit.period().code());
    json.put("timesPerPeriod", habit.timesPerPeriod());
    json.put("thisPeriod", habit.thisPeriod());
    json.put("streak", habit.streak());
    json.put("stopped", habit.stopped());
    return json;
  }

  /** The Life areas by id. */
  private static Map<UUID, GoalsOverview.Area> byId(List<GoalsOverview.Area> areas) {
    Map<UUID, GoalsOverview.Area> byId = new HashMap<>();
    areas.forEach(area -> byId.put(area.id(), area));
    return byId;
  }

  private static Map<String, Object> area(GoalsOverview.Area area) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("id", area.id().toString());
    json.put("name", area.name());
    return json;
  }

  /** The Life area's id and name; {@code null} for none («Без сферы»). */
  @Nullable
  private static Map<String, Object> areaOf(
      @Nullable UUID lifeAreaId, Map<UUID, GoalsOverview.Area> areas) {
    GoalsOverview.Area area = lifeAreaId == null ? null : areas.get(lifeAreaId);
    return area == null ? null : area(area);
  }

  /** A percentage to one decimal. */
  private static double rounded(double percent) {
    return Math.round(percent * 10) / 10.0;
  }
}
