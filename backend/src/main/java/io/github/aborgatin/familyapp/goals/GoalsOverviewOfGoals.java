package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.lists.Lists;
import io.github.aborgatin.familyapp.lists.SeenItem;
import io.github.aborgatin.familyapp.lists.SeenList;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link GoalsOverview} on the module's repositories, with By tasks' steps from the Member's Goal
 * lists through {@link Lists}.
 */
@Service
@Transactional(readOnly = true)
class GoalsOverviewOfGoals implements GoalsOverview {

  /** Life areas in their order, ties by id (as on every device). */
  private static final Comparator<LifeArea> AREA_ORDER =
      Comparator.comparingDouble(LifeArea::position).thenComparing(LifeArea::id);

  /** By creation, ties by id. */
  private static final Comparator<Habit> HABIT_ORDER =
      Comparator.comparing(Habit::createdAt).thenComparing(Habit::id);

  private final GoalsSwitch goalsSwitch;
  private final LifeAreaRepository areas;
  private final GoalRepository goals;
  private final HabitRepository habits;
  private final CheckInRepository checkIns;
  private final AreaRatingRepository ratings;
  private final MonthlyReviewRepository reviews;
  private final Lists lists;
  private final Clock clock;

  GoalsOverviewOfGoals(
      GoalsSwitch goalsSwitch,
      LifeAreaRepository areas,
      GoalRepository goals,
      HabitRepository habits,
      CheckInRepository checkIns,
      AreaRatingRepository ratings,
      MonthlyReviewRepository reviews,
      Lists lists,
      Clock clock) {
    this.goalsSwitch = goalsSwitch;
    this.areas = areas;
    this.goals = goals;
    this.habits = habits;
    this.checkIns = checkIns;
    this.ratings = ratings;
    this.reviews = reviews;
    this.lists = lists;
    this.clock = clock;
  }

  @Override
  public Overview overview(UUID memberId, @Nullable Integer shownYear) {
    goalsSwitch.requireOn(memberId);
    LocalDate today = InstallationDay.today(clock);
    int year = shownYear == null ? today.getYear() : shownYear;
    double marker = YearMarker.percent(year, today);
    List<LifeArea> lifeAreas = lifeAreasOf(memberId);
    Map<UUID, Integer> areaPlace = new HashMap<>();
    lifeAreas.forEach(area -> areaPlace.put(area.id(), areaPlace.size()));
    Map<UUID, List<LocalDate>> daysByHabit = checkInDays(memberId);
    Map<UUID, SeenList> goalLists = goalListsOf(memberId);
    List<GoalSummary> goalsOf =
        goals.findByMemberIdAndYearAndDeletedFalse(memberId, year).stream()
            .sorted(
                Comparator.comparingInt(
                        (Goal goal) ->
                            areaPlace.getOrDefault(goal.details().lifeAreaId(), Integer.MAX_VALUE))
                    .thenComparing(goal -> goal.details().status())
                    .thenComparing(Goal::createdAt)
                    .thenComparing(Goal::id))
            .map(goal -> goalSummary(goal, memberId, marker, daysByHabit, goalLists.get(goal.id())))
            .toList();
    List<HabitSummary> habitsOf =
        habits.findByMemberIdAndDeletedFalse(memberId).stream()
            .sorted(HABIT_ORDER)
            .map(
                habit ->
                    habitSummary(habit, daysByHabit.getOrDefault(habit.id(), List.of()), today))
            .toList();
    return new Overview(
        today,
        year,
        marker,
        lifeAreas.stream().map(GoalsOverviewOfGoals::area).toList(),
        goalsOf,
        habitsOf);
  }

  @Override
  public MonthReview review(UUID memberId, @Nullable YearMonth month) {
    goalsSwitch.requireOn(memberId);
    YearMonth shown = month == null ? defaultMonth(memberId) : month;
    YearMonth before = shown.minusMonths(1);
    Map<UUID, Map<YearMonth, Integer>> valuesByArea = new HashMap<>();
    for (AreaRating rating :
        ratings.findByMemberIdAndMonthInAndDeletedFalse(memberId, List.of(shown, before))) {
      valuesByArea
          .computeIfAbsent(rating.lifeAreaId(), id -> new HashMap<>())
          .put(rating.month(), rating.value());
    }
    List<Rating> rated = new ArrayList<>();
    for (LifeArea area : lifeAreasOf(memberId)) {
      Map<YearMonth, Integer> values = valuesByArea.getOrDefault(area.id(), Map.of());
      Integer value = values.get(shown);
      if (value != null) {
        rated.add(new Rating(area(area), value, values.get(before)));
      }
    }
    Map<UUID, List<LocalDate>> daysByHabit = checkInDays(memberId);
    List<HabitMonth> habitMonths =
        habits.findByMemberIdAndDeletedFalse(memberId).stream()
            .sorted(HABIT_ORDER)
            .filter(habit -> !YearMonth.from(habit.createdOn()).isAfter(shown))
            .flatMap(
                habit ->
                    habitMonth(habit, daysByHabit.getOrDefault(habit.id(), List.of()), shown)
                        .stream())
            .toList();
    List<Achieved> achieved =
        goals
            .findByMemberIdAndAchievedOnBetweenAndDeletedFalse(
                memberId, shown.atDay(1), shown.atEndOfMonth())
            .stream()
            .sorted(Comparator.comparing(Goal::createdAt).thenComparing(Goal::id))
            .map(goal -> new Achieved(goal.id(), goal.details().name(), goal.achievedOn()))
            .toList();
    ZoneId zone = ZoneId.systemDefault();
    int stepsDone = 0;
    for (SeenList goalList : goalListsOf(memberId).values()) {
      stepsDone +=
          (int)
              lists.contents(goalList.id(), memberId, true).items().stream()
                  .filter(SeenItem::done)
                  .filter(
                      item ->
                          item.doneAt() != null
                              && YearMonth.from(item.doneAt().atZone(zone)).equals(shown))
                  .count();
    }
    MonthlyReview.Answers answers =
        reviews
            .findByMemberIdAndMonthAndDeletedFalse(memberId, shown)
            .map(MonthlyReview::answers)
            .orElse(new MonthlyReview.Answers(null, null, null));
    return new MonthReview(
        shown,
        rated,
        habitMonths,
        achieved,
        stepsDone,
        answers.worked(),
        answers.didnt(),
        answers.focus());
  }

  @Override
  public List<Area> lifeAreas(UUID memberId) {
    goalsSwitch.requireOn(memberId);
    return lifeAreasOf(memberId).stream().map(GoalsOverviewOfGoals::area).toList();
  }

  @Override
  public Area lifeArea(UUID memberId, UUID lifeAreaId) {
    goalsSwitch.requireOn(memberId);
    return area(live(areas.findById(lifeAreaId), memberId, "lifeAreaId", lifeAreaId));
  }

  @Override
  public GoalSummary goal(UUID memberId, UUID goalId) {
    goalsSwitch.requireOn(memberId);
    Goal goal = live(goals.findById(goalId), memberId, "goalId", goalId);
    double marker = YearMarker.percent(goal.details().year(), InstallationDay.today(clock));
    return goalSummary(
        goal, memberId, marker, checkInDays(memberId), goalListsOf(memberId).get(goalId));
  }

  @Override
  public HabitSummary habit(UUID memberId, UUID habitId) {
    goalsSwitch.requireOn(memberId);
    Habit habit = live(habits.findById(habitId), memberId, "habitId", habitId);
    return habitSummary(
        habit,
        checkInDays(memberId).getOrDefault(habitId, List.of()),
        InstallationDay.today(clock));
  }

  @Override
  public boolean checkedIn(UUID memberId, UUID habitId, LocalDate day) {
    goalsSwitch.requireOn(memberId);
    live(habits.findById(habitId), memberId, "habitId", habitId);
    return checkIns.existsByHabitIdAndDayAndDeletedFalse(habitId, day);
  }

  /** The Member's row, not deleted; else {@code goals.not_found} with {@code param}. */
  private static <T extends OwnedRow> T live(
      Optional<T> row, UUID memberId, String param, UUID id) {
    return row.filter(found -> found.owner().visibleTo(memberId) && !found.deleted())
        .orElseThrow(() -> Owner.notFound(param, id));
  }

  /**
   * The Habit's Check-ins in the month; none for a Habit stopped all month without a Check-in in
   * it.
   */
  private static Optional<HabitMonth> habitMonth(
      Habit habit, List<LocalDate> days, YearMonth month) {
    int count = (int) days.stream().filter(day -> YearMonth.from(day).equals(month)).count();
    boolean stoppedAllMonth =
        habit.details().stoppedPeriods().stream()
            .anyMatch(stop -> stop.covers(month.atDay(1), month.atEndOfMonth()));
    return count == 0 && stoppedAllMonth
        ? Optional.empty()
        : Optional.of(new HabitMonth(habit.id(), habit.details().name(), count));
  }

  /** The review screen's month by default (web {@code defaultReviewMonth}). */
  private YearMonth defaultMonth(UUID memberId) {
    LocalDate today = InstallationDay.today(clock);
    YearMonth current = YearMonth.from(today);
    YearMonth previous = current.minusMonths(1);
    return today.getDayOfMonth() <= 7
            && !ratings.existsByMemberIdAndMonthAndDeletedFalse(memberId, previous)
        ? previous
        : current;
  }

  private List<LifeArea> lifeAreasOf(UUID memberId) {
    return areas.findByMemberIdAndDeletedFalse(memberId).stream().sorted(AREA_ORDER).toList();
  }

  /** The Member's Check-in days by Habit. */
  private Map<UUID, List<LocalDate>> checkInDays(UUID memberId) {
    return checkIns.findByMemberIdAndDeletedFalse(memberId).stream()
        .collect(
            Collectors.groupingBy(
                CheckIn::habitId, Collectors.mapping(CheckIn::day, Collectors.toList())));
  }

  /** The Member's Goal lists by Goal id. */
  private Map<UUID, SeenList> goalListsOf(UUID memberId) {
    return lists.seenBy(memberId).stream()
        .filter(list -> list.goalId() != null)
        .collect(Collectors.toMap(SeenList::goalId, Function.identity(), (a, b) -> a));
  }

  private static Area area(LifeArea area) {
    return new Area(area.id(), area.name(), area.anchor());
  }

  private GoalSummary goalSummary(
      Goal goal,
      UUID memberId,
      double marker,
      Map<UUID, List<LocalDate>> daysByHabit,
      @Nullable SeenList goalList) {
    Goal.Details details = goal.details();
    GoalProgress progress =
        switch (goal.progressKind()) {
          case NUMBER -> numberProgress(details.numbers(), marker);
          case FROM_HABIT ->
              habitProgress(
                  details.fromHabit(),
                  Progress.checkInsIn(
                      details.year(),
                      daysByHabit.getOrDefault(details.fromHabit().habitId(), List.of())),
                  marker);
          case BY_TASKS -> stepsProgress(goalList, marker);
          case NONE -> null;
        };
    List<SeenItem> openSteps =
        goalList == null ? List.of() : lists.contents(goalList.id(), memberId, false).items();
    return new GoalSummary(
        goal.id(),
        details.name(),
        details.why(),
        details.lifeAreaId(),
        code(details.status()),
        code(goal.progressKind()),
        progress,
        goalList == null ? null : goalList.id(),
        openSteps);
  }

  private static GoalProgress numberProgress(Goal.Numbers numbers, double marker) {
    double percent = Progress.number(numbers.start(), numbers.target(), numbers.current());
    return new GoalProgress(
        numbers.current().doubleValue(),
        numbers.target().doubleValue(),
        numbers.start().doubleValue(),
        numbers.unit(),
        null,
        percent,
        percent >= marker);
  }

  private static GoalProgress habitProgress(Goal.FromHabit fromHabit, int counted, double marker) {
    double percent = Progress.habit(counted, fromHabit.target());
    return new GoalProgress(
        counted, fromHabit.target(), null, null, fromHabit.habitId(), percent, percent >= marker);
  }

  /** By tasks: the Goal list's Done items of all (none without a Goal list). */
  private static GoalProgress stepsProgress(@Nullable SeenList goalList, double marker) {
    int done = goalList == null ? 0 : goalList.done();
    int all = goalList == null ? 0 : goalList.open() + goalList.done();
    double percent = Progress.steps(done, all);
    return new GoalProgress(done, all, null, null, null, percent, percent >= marker);
  }

  /** An enum's lower-case code ({@code from_habit}). */
  private static String code(Enum<?> value) {
    return value.name().toLowerCase(Locale.ROOT);
  }

  private static HabitSummary habitSummary(Habit habit, List<LocalDate> days, LocalDate today) {
    Habit.Details details = habit.details();
    Streak.Rule rule =
        new Streak.Rule(
            details.period(),
            details.timesPerPeriod(),
            habit.createdOn(),
            details.stoppedPeriods());
    return new HabitSummary(
        habit.id(),
        details.name(),
        details.lifeAreaId(),
        code(details.period()),
        details.timesPerPeriod(),
        details.stopped(),
        details.stoppedPeriods().stream().map(stop -> new Stop(stop.from(), stop.to())).toList(),
        Streak.thisPeriod(details.period(), days, today),
        Streak.of(rule, days, today));
  }
}
