package io.github.aborgatin.familyapp.lists.list;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.family.ChildDeleted;
import io.github.aborgatin.familyapp.family.Children;
import io.github.aborgatin.familyapp.lists.GoalDeleted;
import io.github.aborgatin.familyapp.lists.GoalListGoals;
import io.github.aborgatin.familyapp.lists.ListKind;
import io.github.aborgatin.familyapp.lists.ListUnshared;
import io.github.aborgatin.familyapp.lists.Visibility;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * The {@code list} table of the sync push and pull (spec #3; ticket #55). Writes arrive only as
 * Outbox operations and are idempotent by the client's id (S3).
 */
@Service
class ListService implements SyncableTable {

  private final Clock clock;
  private final ListRepository lists;
  private final ItemRepository items;
  private final CategoryRepository categories;
  private final ItemHistoryRepository history;
  private final ItemRecipeRepository recipes;
  private final Children children;
  private final GoalListGoals goals;
  private final PinService pins;
  private final ApplicationEventPublisher events;

  ListService(
      ListRepository lists,
      ItemRepository items,
      CategoryRepository categories,
      ItemHistoryRepository history,
      ItemRecipeRepository recipes,
      Children children,
      GoalListGoals goals,
      PinService pins,
      ApplicationEventPublisher events,
      Clock clock) {
    this.clock = clock;
    this.events = events;
    this.lists = lists;
    this.items = items;
    this.categories = categories;
    this.history = history;
    this.recipes = recipes;
    this.children = children;
    this.goals = goals;
    this.pins = pins;
  }

  @Override
  public String name() {
    return "list";
  }

  /**
   * An upsert creates the List (name, kind and Visibility required; the pushing Member becomes the
   * Owner) or changes only the fields it carries. Only the Owner changes Visibility or deletes the
   * List ({@code list.owner_only}). A delete soft-deletes the List, its Items and its Categories.
   * Delete wins: anything on a deleted List, and deleting an unknown one, is ignored. Another
   * Member's Private List is treated as unknown: {@code list.not_found} (A1).
   *
   * <p>A Child list (spec #81) carries {@code childId} on create only: it never changes ({@code
   * list.child_immutable}), must name a Child ({@code list.child_not_found}; one deleted meanwhile:
   * the create is ignored), and the List must be {@code TODO} or {@code WISH} ({@code
   * list.child_not_shopping}) and stay Shared ({@code list.child_shared_only}). Owner rules are the
   * same as for any List.
   *
   * <p>A Goal list (spec #151) carries {@code goalId} on create only, the same way: it never
   * changes ({@code list.goal_immutable}), must name a Goal of the pusher ({@code
   * list.goal_not_found}; one deleted meanwhile: the create is ignored), and the List must be
   * {@code TODO} ({@code list.goal_todo_only}) and stay Private ({@code list.goal_private_only}).
   * Its pusher, the Goal's Member, is its Owner.
   *
   * <p>Hide done (ticket #93): an upsert of a Todo list may carry {@code hideDone}, the id of one
   * press of «Скрыть» (anything but a UUID is {@code validation.failed}, on another kind {@code
   * list.hide_done_not_todo}); the server then sets the List's {@code doneHiddenAt} to now by its
   * own clock, the way it sets an Item's {@code doneAt}, so the moment never comes from a device.
   * The press that set it, pushed again, changes nothing (S3). Either Member may hide a Shared
   * List.
   *
   * <p>Keep bought in place (ticket #147): an upsert may carry {@code keepBoughtInPlace}, a boolean
   * ({@code validation.failed} otherwise) kept as it is when absent. Only a Shopping list may have
   * it {@code true} ({@code list.keep_bought_not_shopping}). Any Member who sees the List may
   * change it.
   *
   * <p>List icon (ticket #212): an upsert may carry {@code icon} and {@code iconColor}, each a code
   * from {@link ListIcons} or {@code null} (the List kind's icon), kept as they are when absent; an
   * unknown code is {@code list.icon_invalid} / {@code list.icon_color_invalid} with the field in
   * params. Any Member who sees the List may change them, as its name.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<ListEntity> existing = lists.findById(operation.id());
    if (existing.isPresent()
        && !existing.get().deleted()
        && !existing.get().visibleTo(operation.memberId())) {
      throw ListEntity.notFound(operation.id());
    }
    return Outcome.deleteWins(
        operation, existing, this::upsert, list -> delete(list, operation.memberId()));
  }

  private Outcome upsert(Operation operation, Optional<ListEntity> existing) {
    ListDetails details = changed(operation, existing).validate();
    if (existing.isPresent() && existing.get().kind() != details.kind()) {
      throw new ApiException(HttpStatus.CONFLICT, "list.kind_immutable");
    }
    if (existing.isPresent()
        && existing.get().visibility() != details.visibility()
        && !existing.get().ownerId().equals(operation.memberId())) {
      throw ownerOnly();
    }
    if (details.kind() == ListKind.WISH && details.visibility() == Visibility.PRIVATE) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "list.wish_shared_only");
    }
    Optional<String> icon = iconCode(operation, "icon", ListIcons::isPicture, "list.icon_invalid");
    Optional<String> iconColor =
        iconCode(operation, "iconColor", ListIcons::isColor, "list.icon_color_invalid");
    UUID hideDonePress = hideDone(operation, details);
    Boolean keepBoughtInPlace = keepBoughtInPlace(operation, details);
    UUID childId = childId(operation, existing);
    if (childId != null && !childListAllowed(childId, details, existing.isEmpty())) {
      // The Child was deleted meanwhile, and their Child lists with them: delete wins.
      return Outcome.IGNORED;
    }
    UUID goalId = goalId(operation, existing);
    if (goalId != null
        && !goalListAllowed(goalId, details, existing.isEmpty(), operation.memberId())) {
      // The Goal was deleted meanwhile, and its Goal list with it: delete wins.
      return Outcome.IGNORED;
    }
    boolean visibilityChanged =
        existing.isPresent() && existing.get().visibility() != details.visibility();
    ListEntity list =
        existing
            .map(
                found -> {
                  found.replace(details);
                  return found;
                })
            .orElseGet(
                () ->
                    new ListEntity(
                        operation.id(),
                        operation.memberId(),
                        childId,
                        goalId,
                        clock.instant(),
                        details));
    if (operation.has("icon")) {
      list.icon(icon.orElse(null));
    }
    if (operation.has("iconColor")) {
      list.iconColor(iconColor.orElse(null));
    }
    if (keepBoughtInPlace != null) {
      list.keepBoughtInPlace(keepBoughtInPlace);
    }
    if (hideDonePress != null) {
      list.hideDone(hideDonePress, clock.instant());
    }
    lists.saveAndFlush(list);
    if (visibilityChanged) {
      if (list.visibility() == Visibility.PRIVATE) {
        // A Private list's Items have no Assignee; making it Shared again restores none.
        items.clearAssigneesInList(list.id());
        unshared(list);
      }
      // The pull sends the Items with their links to Recipes, Categories and Item history again:
      // with their fields to a Member who may now see the List, as tombstones to one who no longer
      // may.
      items.bumpVersionsInList(list.id());
      categories.bumpVersionsInList(list.id());
      history.bumpVersionsInList(list.id());
      recipes.bumpVersionsInList(list.id());
    }
    return Outcome.APPLIED;
  }

  /**
   * A List icon field as the upsert sets it (ticket #212): empty when it carries none or {@code
   * null} (the List kind's), else a code {@code known} accepts ({@code invalidCode} with the field
   * in params otherwise). Whether the upsert carries the field is {@link Operation#has}: one
   * without it keeps the stored value, so an older client never wipes a chosen icon.
   */
  private static Optional<String> iconCode(
      Operation operation, String field, Predicate<String> known, String invalidCode) {
    String code = operation.text(field);
    if (code != null && !known.test(code)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, invalidCode, Map.of("field", field));
    }
    return Optional.ofNullable(code);
  }

  /**
   * The press of «Скрыть» the upsert carries, if any: {@code hideDone}, only ever a UUID, the
   * press's id ({@code validation.failed} otherwise), and only on a Todo list ({@code
   * list.hide_done_not_todo}).
   */
  @Nullable
  private static UUID hideDone(Operation operation, ListDetails details) {
    UUID press = operation.optionalNonNull("hideDone", operation::uuid);
    if (press == null) {
      return null;
    }
    if (details.kind() != ListKind.TODO) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "list.hide_done_not_todo",
          Map.of("listId", operation.id().toString()));
    }
    return press;
  }

  /**
   * Keep bought in place as the upsert sets it, or {@code null} when it does not carry it: only
   * ever a boolean ({@code validation.failed} otherwise), and {@code true} only on a Shopping list
   * ({@code list.keep_bought_not_shopping}).
   */
  @Nullable
  private static Boolean keepBoughtInPlace(Operation operation, ListDetails details) {
    Boolean keep = operation.optionalNonNull("keepBoughtInPlace", operation::bool);
    if (Boolean.TRUE.equals(keep) && details.kind() != ListKind.SHOPPING) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "list.keep_bought_not_shopping",
          Map.of("listId", operation.id().toString()));
    }
    return keep;
  }

  /**
   * The List's Child after the operation: set by the create and never changed, so an upsert of a
   * known List may only repeat it ({@code list.child_immutable} otherwise).
   */
  @Nullable
  private static UUID childId(Operation operation, Optional<ListEntity> existing) {
    return setOnCreate(operation, existing, "childId", ListEntity::childId, "list.child_immutable");
  }

  /** The List's Goal after the operation, the same way ({@code list.goal_immutable} otherwise). */
  @Nullable
  private static UUID goalId(Operation operation, Optional<ListEntity> existing) {
    return setOnCreate(operation, existing, "goalId", ListEntity::goalId, "list.goal_immutable");
  }

  /**
   * A List's link to its Child or Goal after the operation: the create's {@code field}, and for a
   * known List the stored one, which an upsert may only repeat ({@code immutableCode} otherwise).
   */
  @Nullable
  private static UUID setOnCreate(
      Operation operation,
      Optional<ListEntity> existing,
      String field,
      Function<ListEntity, UUID> stored,
      String immutableCode) {
    UUID carried = operation.uuid(field);
    if (existing.isEmpty()) {
      return carried;
    }
    UUID current = stored.apply(existing.get());
    if (operation.has(field) && !Objects.equals(carried, current)) {
      throw new ApiException(HttpStatus.CONFLICT, immutableCode);
    }
    return current;
  }

  /**
   * The rules of a Child list (spec #81): of kind {@code TODO} or {@code WISH}, and Shared for
   * good. Whether the create goes on: not when the Child was deleted meanwhile (delete wins); a
   * Child that never existed is {@code list.child_not_found}.
   */
  private boolean childListAllowed(UUID childId, ListDetails details, boolean creating) {
    if (details.kind() == ListKind.SHOPPING) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "list.child_not_shopping");
    }
    if (details.visibility() == Visibility.PRIVATE) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "list.child_shared_only");
    }
    if (!creating || children.present(childId)) {
      return true;
    }
    if (!children.known(childId)) {
      throw new ApiException(
          HttpStatus.NOT_FOUND, "list.child_not_found", Map.of("childId", childId.toString()));
    }
    return false;
  }

  /**
   * The rules of a Goal list (spec #151): a Todo list, Private for good, of the Goal's Member.
   * Whether the create goes on: not when the Goal was deleted meanwhile (delete wins); a Goal that
   * never existed, or another Member's, is {@code list.goal_not_found}.
   */
  private boolean goalListAllowed(
      UUID goalId, ListDetails details, boolean creating, UUID memberId) {
    if (details.kind() != ListKind.TODO) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "list.goal_todo_only");
    }
    if (details.visibility() != Visibility.PRIVATE) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "list.goal_private_only");
    }
    if (!creating) {
      return true;
    }
    return switch (goals.presence(goalId, memberId)) {
      case PRESENT -> true;
      case DELETED -> false;
      case UNKNOWN ->
          throw new ApiException(
              HttpStatus.NOT_FOUND, "list.goal_not_found", Map.of("goalId", goalId.toString()));
    };
  }

  private Outcome delete(ListEntity list, UUID memberId) {
    if (!list.ownerId().equals(memberId)) {
      throw ownerOnly();
    }
    deleteWithContent(list);
    return Outcome.APPLIED;
  }

  /**
   * Deleting a Child deletes their Child lists with their Items, whoever owns them (spec #81), in
   * the push operation that deletes the Child. Each goes through {@link #deleteWithContent}, as a
   * List delete does, so its Items, Categories and Item history go with it.
   */
  @EventListener
  void onChildDeleted(ChildDeleted event) {
    lists.findByChildIdAndDeletedFalse(event.childId()).forEach(this::deleteWithContent);
  }

  /**
   * Deleting a Goal deletes its Goal list with its Items (spec #151), in the push operation that
   * deletes the Goal, through {@link #deleteWithContent} like a List delete.
   */
  @EventListener
  void onGoalDeleted(GoalDeleted event) {
    lists.findByGoalIdAndDeletedFalse(event.goalId()).forEach(this::deleteWithContent);
  }

  /**
   * Soft-deletes the List, its Items and their links to Recipes, its Categories, its Item history
   * and its Pins, everyone's (S2); a Shared one is {@link ListUnshared} too.
   */
  private void deleteWithContent(ListEntity list) {
    list.markDeleted();
    lists.saveAndFlush(list);
    items.markDeletedInList(list.id());
    categories.markDeletedInList(list.id());
    history.markDeletedInList(list.id());
    recipes.markDeletedInList(list.id());
    pins.listDeleted(list.id());
    if (list.visibility() == Visibility.SHARED) {
      unshared(list);
    }
  }

  /** The List stopped being Shared (deleted, or made Private), in this operation. */
  private void unshared(ListEntity list) {
    events.publishEvent(new ListUnshared(list.id()));
  }

  private static ApiException ownerOnly() {
    return new ApiException(HttpStatus.FORBIDDEN, "list.owner_only");
  }

  /** The List's fields after the operation: the carried ones over what is stored. */
  private static ListRequest changed(Operation operation, Optional<ListEntity> existing) {
    String name = existing.map(ListEntity::name).orElse(null);
    String kind = existing.map(list -> list.kind().name()).orElse(null);
    String visibility = existing.map(list -> list.visibility().name()).orElse(null);
    // A new List's Unnamed category comes first (0) unless the create says otherwise.
    double unnamedCategoryPosition = existing.map(ListEntity::unnamedCategoryPosition).orElse(0.0);
    return new ListRequest(
        operation.has("name") ? operation.text("name") : name,
        operation.has("kind") ? operation.text("kind") : kind,
        operation.has("visibility") ? operation.text("visibility") : visibility,
        operation.has("unnamedCategoryPosition")
            ? operation.number("unnamedCategoryPosition")
            : Double.valueOf(unnamedCategoryPosition));
  }

  /**
   * Lists changed since {@code version}. Another Member's Private List is never sent with its
   * content (A1): it comes as a tombstone, so a List made Private disappears from the other
   * Member's phone, and a first sync (which drops tombstones) leaves it out. Another Member's Goal
   * list, which never was theirs to see, is left out entirely (spec #151).
   */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        lists.findByVersionGreaterThan(version).stream()
            .filter(list -> !list.leftOutFor(memberId))
            .toList(),
        list -> list.visibleTo(memberId),
        (list, fields) -> {
          fields.put("name", list.name());
          fields.put("kind", list.kind().name());
          fields.put("visibility", list.visibility().name());
          fields.put("unnamedCategoryPosition", list.unnamedCategoryPosition());
          fields.put("ownerId", list.ownerId().toString());
          fields.put("childId", Objects.toString(list.childId(), null));
          fields.put("goalId", Objects.toString(list.goalId(), null));
          fields.put("createdAt", list.createdAt().toString());
          fields.put("doneHiddenAt", Objects.toString(list.doneHiddenAt(), null));
          fields.put("keepBoughtInPlace", list.keepBoughtInPlace());
          fields.put("icon", list.icon());
          fields.put("iconColor", list.iconColor());
        });
  }
}
