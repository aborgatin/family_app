package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.goals.GoalsOverview;
import io.github.aborgatin.familyapp.lists.SeenItem;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The Goals read tools (spec #167 "Tools" Read): {@code get_goals_overview} and {@code
 * get_month_review}, through {@code goals.GoalsOverview}, which answers {@code goals.disabled}
 * while the Member's Goals switch is off. Goal statuses, Progress kinds and Habit periods are
 * lower-case codes ({@code active}, {@code from_habit}, {@code week}); percentages are rounded to
 * one decimal; {@code pace} is {@code ahead} or {@code behind} the Year marker.
 */
@Component
class GoalReads {

  private final Members members;
  private final GoalsOverview goals;
  private final AppUrls urls;
  private final Clock clock;

  GoalReads(Members members, GoalsOverview goals, AppUrls urls, Clock clock) {
    this.members = members;
    this.goals = goals;
    this.urls = urls;
    this.clock = clock;
  }

  /** {@code get_goals_overview(year?=current)}. */
  Map<String, Object> overview(ToolArguments arguments) {
    int thisYear = LocalDate.ofInstant(clock.instant(), ZoneId.systemDefault()).getYear();
    int year = arguments.number("year", thisYear, 2000, 2100);
    GoalsOverview.Overview overview = goals.overview(members.current().id(), year);
    Map<UUID, GoalsOverview.Area> areas = new HashMap<>();
    overview.lifeAreas().forEach(area -> areas.put(area.id(), area));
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
                  Map<String, Object> written = area(area);
                  written.put("anchor", area.anchor());
                  return written;
                })
            .toList());
    answer.put(
        "goals", overview.goals().stream().map(goal -> goal(goal, areas, habitNames)).toList());
    answer.put(
        "habits",
        overview.habits().stream()
            .map(
                habit -> {
                  Map<String, Object> written = new LinkedHashMap<>();
                  written.put("id", habit.id().toString());
                  written.put("name", habit.name());
                  written.put("lifeArea", areaOf(habit.lifeAreaId(), areas));
                  written.put("period", code(habit.period()));
                  written.put("timesPerPeriod", habit.timesPerPeriod());
                  written.put("thisPeriod", habit.thisPeriod());
                  written.put("streak", habit.streak());
                  written.put("stopped", habit.stopped());
                  return written;
                })
            .toList());
    return answer;
  }

  /** {@code get_month_review(month?)}. */
  Map<String, Object> monthReview(ToolArguments arguments) {
    GoalsOverview.MonthReview review =
        goals.review(members.current().id(), arguments.month("month").orElse(null));
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("month", review.month().toString());
    answer.put(
        "ratings",
        review.ratings().stream()
            .map(
                rating -> {
                  Map<String, Object> written = new LinkedHashMap<>();
                  written.put("lifeArea", area(rating.lifeArea()));
                  written.put("value", rating.value());
                  written.put("previous", rating.previous());
                  written.put(
                      "change",
                      rating.previous() == null ? null : rating.value() - rating.previous());
                  return written;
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
      GoalsOverview.GoalOf goal,
      Map<UUID, GoalsOverview.Area> areas,
      Map<UUID, String> habitNames) {
    Map<String, Object> written = new LinkedHashMap<>();
    written.put("id", goal.id().toString());
    written.put("name", goal.name());
    written.put("why", goal.why());
    written.put("lifeArea", areaOf(goal.lifeAreaId(), areas));
    written.put("status", code(goal.status()));
    written.put("progressKind", code(goal.progressKind()));
    written.put("progress", progress(goal.progress(), habitNames));
    written.put("openSteps", goal.openSteps().stream().map(this::step).toList());
    written.put("url", urls.goal(goal.id()));
    return written;
  }

  @Nullable
  private static Map<String, Object> progress(
      @Nullable GoalsOverview.GoalProgress progress, Map<UUID, String> habitNames) {
    if (progress == null) {
      return null;
    }
    Map<String, Object> written = new LinkedHashMap<>();
    if (progress.start() != null) {
      written.put("start", progress.start());
    }
    written.put("value", progress.value());
    written.put("target", progress.target());
    if (progress.start() != null) {
      written.put("unit", progress.unit());
    }
    if (progress.habitId() != null) {
      written.put(
          "habit",
          Map.of(
              "id",
              progress.habitId().toString(),
              "name",
              habitNames.getOrDefault(progress.habitId(), "")));
    }
    written.put("percent", rounded(progress.percent()));
    written.put("pace", progress.ahead() ? "ahead" : "behind");
    return written;
  }

  private Map<String, Object> step(SeenItem item) {
    Map<String, Object> written = new LinkedHashMap<>();
    written.put("id", item.id().toString());
    written.put("name", item.name());
    written.put("dueDate", item.dueDate() == null ? null : item.dueDate().toString());
    written.put("url", urls.item(item.listId(), item.id()));
    return written;
  }

  private static Map<String, Object> area(GoalsOverview.Area area) {
    Map<String, Object> written = new LinkedHashMap<>();
    written.put("id", area.id().toString());
    written.put("name", area.name());
    return written;
  }

  /** The Life area's id and name; {@code null} for none («Без сферы»). */
  @Nullable
  private static Map<String, Object> areaOf(
      @Nullable UUID lifeAreaId, Map<UUID, GoalsOverview.Area> areas) {
    GoalsOverview.Area area = lifeAreaId == null ? null : areas.get(lifeAreaId);
    return area == null ? null : area(area);
  }

  private static String code(String name) {
    return name.toLowerCase(Locale.ROOT);
  }

  /** A percentage to one decimal. */
  private static double rounded(double percent) {
    return Math.round(percent * 10) / 10.0;
  }
}
