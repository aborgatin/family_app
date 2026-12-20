package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * The {@code life_area} table of the sync push and pull (spec #151 "Life areas", ticket #155), and
 * the starter set the Goals switch creates the first time it goes on. No limit on their number.
 */
@Service
class LifeAreaService implements SyncableTable {

  /** The starter set, in this order (spec #151 user story 10). Anchors are empty. */
  static final List<String> STARTER_SET =
      List.of(
          "Здоровье и спорт",
          "Семья и дети",
          "Отношения",
          "Работа",
          "Деньги",
          "Развитие",
          "Друзья",
          "Отдых и хобби",
          "Дом");

  private final LifeAreaRepository areas;
  private final AreaRatingService ratings;
  private final GoalService goals;
  private final HabitService habits;

  LifeAreaService(
      LifeAreaRepository areas, AreaRatingService ratings, GoalService goals, HabitService habits) {
    this.areas = areas;
    this.ratings = ratings;
    this.goals = goals;
    this.habits = habits;
  }

  @Override
  public String name() {
    return "life_area";
  }

  /**
   * Creates the Member's starter Life areas, at positions 1 to 9, with the server's ids. Called by
   * the Goals switch, in its transaction, only while the profile's {@code areasSeeded} is not set.
   */
  void seed(Owner owner) {
    for (int i = 0; i < STARTER_SET.size(); i++) {
      areas.saveAndFlush(new LifeArea(UUID.randomUUID(), owner, STARTER_SET.get(i), null, i + 1));
    }
  }

  /**
   * An upsert of an unknown id creates the pusher's Life area ({@code name} and {@code position}
   * required, {@code anchor} optional); of a known one changes the {@code name} (required), {@code
   * anchor} and {@code position} it carries. A delete soft-deletes it with its Area ratings and
   * moves its Goals and Habits to «Без сферы». Delete wins. Another Member's Life area is {@code
   * goals.not_found}.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<LifeArea> existing = areas.findById(operation.id());
    if (existing.isPresent() && !existing.get().owner().visibleTo(operation.memberId())) {
      throw Owner.notFound("lifeAreaId", operation.id());
    }
    return Outcome.deleteWins(operation, existing, this::upsert, this::delete);
  }

  private Outcome upsert(Operation operation, Optional<LifeArea> existing) {
    FieldErrors errors = new FieldErrors();
    String name = operation.trimmedText("name");
    if ((existing.isEmpty() || operation.has("name")) && name == null) {
      errors.add("name", FieldErrors.REQUIRED);
    }
    Double position = operation.number("position");
    if ((existing.isEmpty() || operation.has("position")) && position == null) {
      errors.add("position", FieldErrors.REQUIRED);
    }
    String anchor = operation.trimmedText("anchor");
    errors.throwIfAny();
    if (existing.isEmpty()) {
      areas.saveAndFlush(
          new LifeArea(operation.id(), new Owner(operation.memberId()), name, anchor, position));
      return Outcome.APPLIED;
    }
    LifeArea area = existing.get();
    if (name != null) {
      area.rename(name);
    }
    if (operation.has("anchor")) {
      area.anchorTo(anchor);
    }
    if (position != null) {
      area.moveTo(position);
    }
    areas.saveAndFlush(area);
    return Outcome.APPLIED;
  }

  private Outcome delete(LifeArea area) {
    ratings.deleteRatingsOf(area.id());
    goals.leaveLifeArea(area.id());
    habits.leaveLifeArea(area.id());
    area.markDeleted();
    areas.saveAndFlush(area);
    return Outcome.APPLIED;
  }

  /** Only the Member's own Life areas: another Member's are left out, not even tombstoned. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        areas.findByVersionGreaterThan(version).stream()
            .filter(area -> area.owner().visibleTo(memberId))
            .toList(),
        (area, fields) -> {
          fields.put("memberId", area.owner().memberId());
          fields.put("name", area.name());
          fields.put("anchor", area.anchor());
          fields.put("position", area.position());
        });
  }
}
