package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.lists.GoalDeleted;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * The {@code goal} table of the sync push and pull (spec #151 "Yearly Goals", ticket #157): a
 * Member's Goal for this year or next, measured by a Number, by its Goal list's Done items (By
 * tasks, ticket #158, counted by the client) or by nothing (None), with its Goal status. Past
 * years' Goals stay editable.
 */
@Service
class GoalService implements SyncableTable {

  private final GoalRepository goals;
  private final LifeAreaRepository areas;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  GoalService(
      GoalRepository goals,
      LifeAreaRepository areas,
      ApplicationEventPublisher events,
      Clock clock) {
    this.goals = goals;
    this.areas = areas;
    this.events = events;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "goal";
  }

  /**
   * An upsert of an unknown id creates the pusher's Goal ({@code year}, {@code name}, {@code
   * status} and {@code progressKind} required; a NUMBER Goal also {@code start} and {@code target},
   * {@code current} starting at {@code start}). Its year is this year or next ({@code
   * goal.year_out_of_range}). An upsert of a known one changes the fields it carries, a NUMBER
   * Goal's numbers too, its year only to this year or next; its {@code progressKind} never changes
   * ({@code goal.progress_kind_immutable}). A NUMBER Goal's target differs from its start ({@code
   * goal.target_equals_start}), above or below it. ACHIEVED stamps {@code achievedOn} with the
   * server's date, leaving it clears it. A Life area that is deleted leaves the Goal in «Без
   * сферы»; another Member's, or none, is {@code goals.not_found}, as is any operation on another
   * Member's Goal. A delete soft-deletes it, and its Goal list with its Items ({@link GoalDeleted},
   * in the same operation).
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<Goal> existing = goals.findById(operation.id());
    if (existing.isPresent() && !existing.get().owner().visibleTo(operation.memberId())) {
      throw Owner.notFound("goalId", operation.id());
    }
    return Outcome.deleteWins(operation, existing, this::upsert, this::delete);
  }

  private Outcome upsert(Operation operation, Optional<Goal> existing) {
    FieldErrors errors = new FieldErrors();
    Goal.Details current = existing.map(Goal::details).orElse(null);
    CarriedOrKept<Goal.Details> carried = new CarriedOrKept<>(operation, current);
    Goal.ProgressKind kind = progressKind(operation, existing.orElse(null), errors);
    Integer year =
        carried.field(
            "year",
            () -> wholeNumber(errors, "year", operation.number("year")),
            Goal.Details::year);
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
            Goal.Details::name);
    String why = carried.field("why", () -> operation.trimmedText("why"), Goal.Details::why);
    UUID lifeAreaId =
        carried.field(
            "lifeAreaId",
            () -> errors.uuid("lifeAreaId", operation.text("lifeAreaId")),
            Goal.Details::lifeAreaId);
    Goal.Status status =
        carried.field(
            "status",
            () -> errors.requiredChoice("status", operation.text("status"), Goal.Status.values()),
            Goal.Details::status);
    Goal.Numbers numbers =
        kind == Goal.ProgressKind.NUMBER
            ? numbers(operation, current == null ? null : current.numbers(), errors)
            : null;
    errors.throwIfAny();
    if (current == null || year != current.year()) {
      checkYear(year);
    }
    if (numbers != null && numbers.target().compareTo(numbers.start()) == 0) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "goal.target_equals_start");
    }
    Goal.Details details =
        new Goal.Details(
            year, name, why, liveLifeArea(lifeAreaId, operation.memberId()), status, numbers);
    Goal goal =
        existing.orElseGet(
            () -> new Goal(operation.id(), new Owner(operation.memberId()), kind, clock.instant()));
    goal.change(details, today());
    goals.saveAndFlush(goal);
    return Outcome.APPLIED;
  }

  /**
   * The Goal's Progress kind: required for a new one; for a known one, its own, a different one
   * carried being {@code goal.progress_kind_immutable}.
   */
  @Nullable
  private static Goal.ProgressKind progressKind(
      Operation operation, @Nullable Goal goal, FieldErrors errors) {
    if (goal == null) {
      return errors.requiredChoice(
          "progressKind", operation.text("progressKind"), Goal.ProgressKind.values());
    }
    if (operation.has("progressKind")
        && !goal.progressKind().name().equals(operation.text("progressKind"))) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "goal.progress_kind_immutable");
    }
    return goal.progressKind();
  }

  /** A NUMBER Goal's numbers: those carried over {@code kept} (a new Goal carries the rest). */
  @Nullable
  private static Goal.Numbers numbers(
      Operation operation, @Nullable Goal.Numbers kept, FieldErrors errors) {
    CarriedOrKept<Goal.Numbers> carried = new CarriedOrKept<>(operation, kept);
    BigDecimal start =
        carried.field(
            "start",
            () -> decimal(errors, "start", operation.number("start"), true),
            Goal.Numbers::start);
    BigDecimal target =
        carried.field(
            "target",
            () -> decimal(errors, "target", operation.number("target"), true),
            Goal.Numbers::target);
    BigDecimal current =
        carried.field(
            "current",
            () -> decimal(errors, "current", operation.number("current"), kept != null),
            Goal.Numbers::current);
    String unit = carried.field("unit", () -> operation.trimmedText("unit"), Goal.Numbers::unit);
    if (start == null || target == null) {
      return null;
    }
    return new Goal.Numbers(start, target, current == null ? start : current, unit);
  }

  @Nullable
  private static BigDecimal decimal(
      FieldErrors errors, String field, @Nullable Double value, boolean required) {
    if (value == null) {
      if (required) {
        errors.add(field, FieldErrors.REQUIRED);
      }
      return null;
    }
    return BigDecimal.valueOf(value);
  }

  @Nullable
  private static Integer wholeNumber(FieldErrors errors, String field, @Nullable Double value) {
    if (value == null) {
      errors.add(field, FieldErrors.REQUIRED);
      return null;
    }
    if (value != Math.rint(value) || Math.abs(value) > 9999) {
      errors.add(field, FieldErrors.VALUE_INVALID);
      return null;
    }
    return value.intValue();
  }

  /**
   * The Life area the Goal is in: {@code null} for none, and for a deleted one (its Goals are in
   * «Без сферы»); another Member's, or one that never existed, is {@code goals.not_found}.
   */
  @Nullable
  private UUID liveLifeArea(@Nullable UUID lifeAreaId, UUID memberId) {
    if (lifeAreaId == null) {
      return null;
    }
    LifeArea area =
        areas
            .findById(lifeAreaId)
            .filter(found -> found.owner().visibleTo(memberId))
            .orElseThrow(() -> Owner.notFound("lifeAreaId", lifeAreaId));
    return area.deleted() ? null : lifeAreaId;
  }

  /**
   * This year or next, in the installation's time zone with a day's leeway either way: a Member a
   * day behind may still write last year's Goal on January 1st, and one a day ahead the year after
   * next on December 31st.
   */
  private void checkYear(int year) {
    LocalDate today = today();
    int earliest = today.minusDays(1).getYear();
    int latest = today.plusDays(1).getYear() + 1;
    if (year < earliest || year > latest) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "goal.year_out_of_range");
    }
  }

  private LocalDate today() {
    return LocalDate.ofInstant(clock.instant(), ZoneId.systemDefault());
  }

  /**
   * Picks each field of what the operation writes: read from the operation when it carries it, or
   * when there is nothing {@code kept} yet (a new Goal); otherwise the kept value.
   */
  private record CarriedOrKept<D>(Operation operation, @Nullable D kept) {

    @Nullable
    <T> T field(String name, Supplier<T> read, Function<D, T> keep) {
      return kept == null || operation.has(name) ? read.get() : keep.apply(kept);
    }
  }

  private Outcome delete(Goal goal) {
    goal.markDeleted();
    goals.saveAndFlush(goal);
    events.publishEvent(new GoalDeleted(goal.id()));
    return Outcome.APPLIED;
  }

  /**
   * Moves the Life area's Goals, of every year, to «Без сферы»: called by {@code LifeAreaService}
   * when it deletes the Life area, in the same push.
   */
  void leaveLifeArea(UUID lifeAreaId) {
    for (Goal goal : goals.findByLifeAreaIdAndDeletedFalse(lifeAreaId)) {
      goal.leaveLifeArea();
      goals.saveAndFlush(goal);
    }
  }

  /** Only the Member's own Goals: another Member's are left out, not even tombstoned. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        goals.findByVersionGreaterThan(version).stream()
            .filter(goal -> goal.owner().visibleTo(memberId))
            .toList(),
        (goal, fields) -> {
          Goal.Details details = goal.details();
          Goal.Numbers numbers = details.numbers();
          fields.put("memberId", goal.owner().memberId());
          fields.put("year", details.year());
          fields.put("name", details.name());
          fields.put("why", details.why());
          fields.put("lifeAreaId", details.lifeAreaId());
          fields.put("status", details.status());
          fields.put("achievedOn", goal.achievedOn() == null ? null : goal.achievedOn().toString());
          fields.put("progressKind", goal.progressKind());
          fields.put("start", numbers == null ? null : numbers.start().doubleValue());
          fields.put("target", numbers == null ? null : numbers.target().doubleValue());
          fields.put("current", numbers == null ? null : numbers.current().doubleValue());
          fields.put("unit", numbers == null ? null : numbers.unit());
          fields.put("createdAt", goal.createdAt().toString());
        });
  }
}
