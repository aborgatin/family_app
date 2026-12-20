package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * The {@code habit} table of the sync push and pull (spec #151 "Habits", ticket #160; ADR-0011): a
 * Member's «N раз в день / неделю / месяц», stopped and resumed by the client, which also writes
 * the days it was stopped (for the Streak, counted by the client).
 */
@Service
class HabitService implements SyncableTable {

  private static final String STOPPED_PERIODS = "stoppedPeriods";

  private final HabitRepository habits;
  private final LiveLifeAreas areas;
  private final CheckInService checkIns;
  private final GoalService goals;
  private final Clock clock;

  HabitService(
      HabitRepository habits,
      LiveLifeAreas areas,
      CheckInService checkIns,
      GoalService goals,
      Clock clock) {
    this.habits = habits;
    this.areas = areas;
    this.checkIns = checkIns;
    this.goals = goals;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "habit";
  }

  /**
   * An upsert of an unknown id creates the pusher's Habit ({@code name}, {@code period}, {@code
   * timesPerPeriod} and {@code createdOn} required; {@code lifeAreaId}, {@code stopped} and {@code
   * stoppedPeriods} optional, not stopped by default); of a known one changes the fields it
   * carries, {@code createdOn} never; the server sets {@code createdAt}, the order they are listed
   * in. {@code timesPerPeriod} is a whole number, 1 for DAY, 1–7 for WEEK, 1–28 for MONTH ({@code
   * habit.target_out_of_range}). {@code stoppedPeriods} is a list of {@code {from, to}} days,
   * {@code to} on or after {@code from}, or {@code null} while it lasts. A Life area that is
   * deleted leaves it in «Без сферы»; another Member's, or none, is {@code goals.not_found}, as is
   * any operation on another Member's Habit. A delete soft-deletes it with its Check-ins and turns
   * the Goals counting it into NUMBER Goals ({@link GoalService#countManually}), in the same
   * operation. Delete wins.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<Habit> existing =
        OwnedRow.ofPusher(habits.findById(operation.id()), operation, "habitId");
    return Outcome.deleteWins(operation, existing, this::upsert, this::delete);
  }

  private Outcome upsert(Operation operation, Optional<Habit> existing) {
    FieldErrors errors = new FieldErrors();
    CarriedOrKept<Habit.Details> carried =
        new CarriedOrKept<>(operation, existing.map(Habit::details).orElse(null));
    String name =
        carried.field(
            "name",
            () -> {
              String text = operation.trimmedText("name");
              if (text == null) {
                errors.add("name", FieldErrors.REQUIRED);
              }
              return text;
            },
            Habit.Details::name);
    UUID lifeAreaId =
        carried.field(
            "lifeAreaId",
            () -> errors.uuid("lifeAreaId", operation.text("lifeAreaId")),
            Habit.Details::lifeAreaId);
    Habit.Period period =
        carried.field(
            "period",
            () -> errors.requiredChoice("period", operation.text("period"), Habit.Period.values()),
            Habit.Details::period);
    Double times =
        carried.field(
            "timesPerPeriod",
            () -> {
              Double number = operation.number("timesPerPeriod");
              if (number == null) {
                errors.add("timesPerPeriod", FieldErrors.REQUIRED);
              }
              return number;
            },
            details -> Double.valueOf(details.timesPerPeriod()));
    Boolean stopped =
        carried.field(
            "stopped",
            () ->
                operation.has("stopped")
                    ? errors.requiredBoolean("stopped", operation.fields().get("stopped"))
                    : Boolean.FALSE,
            Habit.Details::stopped);
    List<Habit.StoppedPeriod> stoppedPeriods =
        carried.field(
            STOPPED_PERIODS,
            () ->
                operation.has(STOPPED_PERIODS)
                    ? stoppedPeriods(operation.fields().get(STOPPED_PERIODS), errors)
                    : List.of(),
            Habit.Details::stoppedPeriods);
    LocalDate createdOn =
        existing.isEmpty()
            ? errors.requiredParsed("createdOn", operation.text("createdOn"), LocalDate::parse)
            : null;
    errors.throwIfAny();
    if (!WholeNumbers.isWhole(times) || times < 1 || times > period.mostTimes) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "habit.target_out_of_range");
    }
    Habit.Details details =
        new Habit.Details(
            name,
            areas.liveOrNone(lifeAreaId, operation.memberId()),
            period,
            times.intValue(),
            stopped,
            stoppedPeriods);
    Habit habit =
        existing.orElseGet(
            () ->
                new Habit(
                    operation.id(), new Owner(operation.memberId()), createdOn, clock.instant()));
    habit.change(details);
    habits.saveAndFlush(habit);
    return Outcome.APPLIED;
  }

  /**
   * The days a Habit was stopped as pushed: a list of {@code {from, to}}, each a day written {@code
   * YYYY-MM-DD}, {@code to} on or after {@code from} or {@code null} (still stopped). Anything else
   * is {@code value.invalid} for the field.
   */
  @Nullable
  private static List<Habit.StoppedPeriod> stoppedPeriods(
      @Nullable Object value, FieldErrors errors) {
    List<Habit.StoppedPeriod> periods = new ArrayList<>();
    if (value instanceof List<?> list) {
      for (Object item : list) {
        Habit.StoppedPeriod period = stoppedPeriod(item);
        if (period == null) {
          break;
        }
        periods.add(period);
      }
      if (periods.size() == list.size()) {
        return periods;
      }
    }
    errors.add(STOPPED_PERIODS, FieldErrors.VALUE_INVALID);
    return null;
  }

  @Nullable
  private static Habit.StoppedPeriod stoppedPeriod(@Nullable Object item) {
    if (!(item instanceof Map<?, ?> map)
        || !(map.get("from") instanceof String from)
        || !(map.get("to") == null || map.get("to") instanceof String)) {
      return null;
    }
    String to = (String) map.get("to");
    try {
      LocalDate first = LocalDate.parse(from);
      if (to != null && LocalDate.parse(to).isBefore(first)) {
        return null;
      }
    } catch (DateTimeParseException e) {
      return null;
    }
    return new Habit.StoppedPeriod(from, to);
  }

  private Outcome delete(Habit habit) {
    goals.countManually(habit.id(), checkIns.deleteCheckInsOf(habit.id()));
    habit.markDeleted();
    habits.saveAndFlush(habit);
    return Outcome.APPLIED;
  }

  /**
   * Moves the Life area's Habits to «Без сферы»: called by {@code LifeAreaService} when it deletes
   * the Life area, in the same push.
   */
  void leaveLifeArea(UUID lifeAreaId) {
    for (Habit habit : habits.findByLifeAreaIdAndDeletedFalse(lifeAreaId)) {
      habit.leaveLifeArea();
      habits.saveAndFlush(habit);
    }
  }

  /** Only the Member's own Habits: another Member's are left out, not even tombstoned. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        OwnedRow.visibleTo(habits.findByVersionGreaterThan(version), memberId),
        (habit, fields) -> {
          Habit.Details details = habit.details();
          fields.put("memberId", habit.owner().memberId());
          fields.put("name", details.name());
          fields.put("lifeAreaId", details.lifeAreaId());
          fields.put("period", details.period());
          fields.put("timesPerPeriod", details.timesPerPeriod());
          fields.put("stopped", details.stopped());
          fields.put(
              STOPPED_PERIODS,
              details.stoppedPeriods().stream()
                  .map(
                      period -> {
                        Map<String, Object> written = new HashMap<>();
                        written.put("from", period.from());
                        written.put("to", period.to());
                        return written;
                      })
                  .toList());
          fields.put("createdOn", habit.createdOn().toString());
          fields.put("createdAt", habit.createdAt().toString());
        });
  }
}
