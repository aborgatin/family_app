package io.github.aborgatin.familyapp.lists.list;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.lists.ItemAdded;
import io.github.aborgatin.familyapp.lists.ItemAssigned;
import io.github.aborgatin.familyapp.lists.ListKind;
import io.github.aborgatin.familyapp.lists.Visibility;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import io.github.aborgatin.familyapp.sync.TimeOfDay;
import io.github.aborgatin.familyapp.time.InstallationTime;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * The {@code item} table of the sync push and pull (spec #3; ticket #57). Writes arrive only as
 * Outbox operations and are idempotent by the client's id (S3). An Item is seen and changed only by
 * the Members who may see its List (A1).
 */
@Service
class ItemService implements SyncableTable {

  private final Clock clock;
  private final ItemRepository items;
  private final CategoryRepository categories;
  private final VisibleLists visibleLists;
  private final ItemRecipeRepository links;
  private final ItemHistoryService history;
  private final Members members;
  private final ApplicationEventPublisher events;

  ItemService(
      ItemRepository items,
      CategoryRepository categories,
      VisibleLists visibleLists,
      ItemRecipeRepository links,
      ItemHistoryService history,
      Members members,
      ApplicationEventPublisher events,
      Clock clock) {
    this.clock = clock;
    this.items = items;
    this.categories = categories;
    this.visibleLists = visibleLists;
    this.links = links;
    this.history = history;
    this.members = members;
    this.events = events;
  }

  @Override
  public String name() {
    return "item";
  }

  /**
   * An upsert creates the Item ({@code listId} and {@code text} required; the pushing Member
   * becomes the Creator) or changes only the fields it carries; the List never changes. A delete
   * soft-deletes. Delete wins: anything on a deleted Item, creating one in a deleted List, and
   * deleting an unknown one, is ignored. An Item of another Member's Private List, or in an unknown
   * List, is {@code list.not_found} (A1).
   *
   * <p>An Item × on a Recipe's chip took back (#256) is deleted too, but not by a Member: an upsert
   * that carries {@code typed} (its name asked for, or the × undone) or marks it Done (bought
   * before that device saw the ×) brings it back; a delete makes it deleted for good. Any other
   * upsert changes it and is ignored: it stays deleted, and the × undone brings the change too.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<ItemEntity> existing = items.findById(operation.id());
    // Looked up once: a change needs the List again for its Category and Item history.
    Optional<ListEntity> list =
        existing
            .filter(item -> !item.deleted() || item.takenBack())
            .map(item -> visibleLists.find(item.listId(), operation.memberId()));
    if (existing.isPresent() && existing.get().takenBack() && !list.orElseThrow().deleted()) {
      ItemEntity item = existing.get();
      settleTakenBack(operation, item);
      if (item.takenBack()) {
        change(operation, item, list.orElseThrow());
        return Outcome.IGNORED;
      }
    }
    return Outcome.deleteWins(
        operation,
        existing,
        (upsert, item) ->
            item.isPresent() ? change(upsert, item.get(), list.orElseThrow()) : create(upsert),
        this::delete);
  }

  /**
   * Puts the taken back Item on its List again when the operation shows a reason for it, or deletes
   * it for good by a Member's delete; else it stays taken back.
   */
  private void settleTakenBack(Operation operation, ItemEntity item) {
    if (operation.type() == Operation.Type.DELETE) {
      item.markDeleted();
      items.saveAndFlush(item);
    } else if (operation.has("typed")) {
      bringBack(item);
    } else if (operation.has("done") && done(operation)) {
      bringBack(item);
      item.type(true);
    }
  }

  /** The Item is back on its List, in its Category unless that was deleted meanwhile. */
  void bringBack(ItemEntity item) {
    item.bringBack();
    if (item.categoryId() != null
        && categories.findById(item.categoryId()).filter(found -> !found.deleted()).isEmpty()) {
      item.moveTo(null);
    }
  }

  private Outcome create(Operation operation) {
    UUID listId = RequestFields.listId(operation);
    ListEntity list = visibleLists.find(listId, operation.memberId());
    if (list.deleted()) {
      return Outcome.IGNORED;
    }
    ItemDetails details =
        new ItemRequest(operation.text("text"), operation.text("description")).validate();
    boolean done = operation.has("done") && done(operation);
    UUID categoryId = operation.has("categoryId") ? categoryId(operation, list) : null;
    DueDate dueDate = dueDate(operation, DueDate.NONE, list);
    Repeat repeat = repeat(operation, null, dueDate, list);
    UUID assigneeId = assigneeId(operation, null, list);
    Boolean typed = operation.optionalNonNull("typed", operation::bool);
    Instant now = clock.instant();
    ItemEntity item = new ItemEntity(operation.id(), listId, operation.memberId(), now, details);
    item.moveTo(categoryId);
    item.due(dueDate);
    item.repeat(repeat);
    item.assignTo(assigneeId);
    item.type(!Boolean.FALSE.equals(typed));
    item.markDone(done, operation.memberId(), now);
    save(item, done, now);
    history.used(list, item.text(), item.categoryId(), now);
    events.publishEvent(new ItemAdded(listId, item.id(), operation.memberId(), operation.via()));
    assigned(item, null, operation);
    return Outcome.APPLIED;
  }

  /** Changes a live or taken back Item of {@code list} (its own, seen by the Member: apply). */
  private Outcome change(Operation operation, ItemEntity item, ListEntity list) {
    RequestFields.sameList(operation, item.listId());
    ItemDetails details =
        new ItemRequest(
                operation.has("text") ? operation.text("text") : item.text(),
                operation.has("description") ? operation.text("description") : item.description())
            .validate();
    boolean done = operation.has("done") ? done(operation) : item.done();
    UUID categoryId = operation.has("categoryId") ? categoryId(operation, list) : item.categoryId();
    DueDate dueDate = dueDate(operation, item.dueDate(), list);
    Repeat repeat = repeat(operation, item.repeat(), dueDate, list);
    UUID assigneeId = assigneeId(operation, item.assigneeId(), list);
    boolean opens = item.done() && !done;
    Boolean typed = operation.optionalNonNull("typed", operation::bool);
    if (typed == null && opens && !item.typed() && !operation.has("untick")) {
      // An app from before #256 opens it so when its name is typed: never lose what was asked for.
      typed = true;
    }
    // The history keeps a name when it is given (a new text) or used again (Done → open).
    boolean nameUsed = !details.text().equals(item.text()) || opens;
    boolean moved = !Objects.equals(categoryId, item.categoryId());
    boolean turnsDone = done && !item.done();
    UUID previousAssigneeId = item.assigneeId();
    Instant now = clock.instant();
    item.replace(details);
    item.moveTo(categoryId);
    item.due(dueDate);
    item.repeat(repeat);
    item.assignTo(assigneeId);
    if (typed != null && (typed || opens)) {
      // For a Recipe, only one that was not on the List: an open one is there for its own reason.
      item.type(typed);
    }
    item.markDone(done, operation.memberId(), now);
    // Turning Done true again (the other device's tick) is no turn, so it adds no second copy.
    save(item, turnsDone, now);
    if (nameUsed) {
      history.used(list, item.text(), item.categoryId(), now);
    } else if (moved) {
      history.moved(list, item.text(), item.categoryId());
    }
    assigned(item, previousAssigneeId, operation);
    if (typed != null && operation.has("done")) {
      addedAgain(item, opens);
    }
    return Outcome.APPLIED;
  }

  /**
   * The bought Item was added again, by its name or for a Recipe: what it was bought for before is
   * over, so its links go. One that was open here all along (the device saw it bought) keeps them,
   * and that device, which dropped them, gets them again.
   */
  private void addedAgain(ItemEntity item, boolean opened) {
    if (opened) {
      links.markDeletedOfItem(item.id());
    } else {
      links.bumpVersionsOfItem(item.id());
    }
  }

  /** Announces a new Assignee of the Item (spec #104), inside the push operation. */
  private void assigned(ItemEntity item, @Nullable UUID previousAssigneeId, Operation operation) {
    UUID assigneeId = item.assigneeId();
    if (assigneeId != null && !assigneeId.equals(previousAssigneeId)) {
      events.publishEvent(
          new ItemAssigned(item.id(), assigneeId, operation.memberId(), operation.via()));
    }
  }

  /**
   * Saves the Item. One that this operation turns Done (created Done, or changed from open) and
   * leaves with a Repeat hands its Repeat on to a new open Item, its next occurrence (ADR-0009).
   */
  private void save(ItemEntity item, boolean turnsDone, Instant now) {
    ItemEntity next =
        turnsDone && item.repeat() != null
            ? item.nextOccurrence(UUID.randomUUID(), now, today())
            : null;
    items.saveAndFlush(item);
    if (next != null) {
      items.saveAndFlush(next);
    }
  }

  /**
   * Today by the server's clock in the installation's time zone: the JVM's default zone, which the
   * container's {@code TZ} sets (deployment.md).
   */
  private LocalDate today() {
    return InstallationTime.today(clock);
  }

  private Outcome delete(ItemEntity item) {
    item.markDeleted();
    items.saveAndFlush(item);
    links.markDeletedOfItem(item.id());
    return Outcome.APPLIED;
  }

  /**
   * The operation's {@code categoryId}: {@code null} is the Unnamed category. It must be a Category
   * of the Item's own List, which must be a Shopping list ({@code item.category_not_found}
   * otherwise). A Category deleted meanwhile gives {@code null}: the Item is kept, in the Unnamed
   * category, rather than lost (spec #4, user story 50).
   */
  @Nullable
  private UUID categoryId(Operation operation, ListEntity list) {
    UUID categoryId = operation.uuid("categoryId");
    if (categoryId == null) {
      return null;
    }
    CategoryEntity category =
        categories
            .findById(categoryId)
            .filter(found -> found.listId().equals(list.id()))
            .filter(found -> list.kind() == ListKind.SHOPPING)
            .orElseThrow(
                () ->
                    new ApiException(
                        HttpStatus.NOT_FOUND,
                        "item.category_not_found",
                        Map.of("categoryId", categoryId.toString())));
    return category.deleted() ? null : categoryId;
  }

  /**
   * The Due date the operation leaves on an Item of {@code list} that had {@code stored}: {@code
   * dueDate} ({@code YYYY-MM-DD} or {@code null}) and {@code dueTime} ({@code HH:MM} or {@code
   * null}) are each their own field (Last write wins per field), and setting {@code dueDate} to
   * {@code null} removes the time too. Rejected: either field on an Item of a List that is not a
   * Todo list ({@code item.list_not_todo}), a malformed value ({@code validation.failed}, {@code
   * value.invalid}), and a time left without a day ({@code item.due_time_without_due_date}).
   */
  private static DueDate dueDate(Operation operation, DueDate stored, ListEntity list) {
    if (!carriesTodoField(operation, list, "dueDate", "dueTime")) {
      return stored;
    }
    FieldErrors errors = new FieldErrors();
    LocalDate day =
        operation.has("dueDate") ? errors.date("dueDate", operation.text("dueDate")) : stored.day();
    LocalTime time = day == null ? null : stored.time();
    if (operation.has("dueTime")) {
      time = errors.parsed("dueTime", operation.text("dueTime"), TimeOfDay::parse);
    }
    errors.throwIfAny();
    if (time != null && day == null) {
      throw new ApiException(HttpStatus.CONFLICT, "item.due_time_without_due_date");
    }
    return new DueDate(day, time);
  }

  /**
   * The Repeat the operation leaves on an Item of {@code list} that had {@code stored}, now with
   * {@code dueDate}: {@code repeat} is one of {@link Repeat} by its exact name, or {@code null} for
   * none; without the field the stored one stays, unless the Due date is gone, which takes the
   * Repeat with it. Rejected: the field, even {@code null}, on an Item of a List that is not a Todo
   * list ({@code item.list_not_todo}), an unknown value ({@code validation.failed}, {@code
   * value.invalid}), and a Repeat on an Item left without a Due date ({@code
   * item.repeat_without_due_date}), and any Repeat on an Item of a Goal list ({@code
   * goal_list.repeat_not_allowed}; spec #151: a repeated action is a Habit).
   */
  @Nullable
  private static Repeat repeat(
      Operation operation, @Nullable Repeat stored, DueDate dueDate, ListEntity list) {
    if (!carriesTodoField(operation, list, "repeat")) {
      return dueDate.day() == null ? null : stored;
    }
    FieldErrors errors = new FieldErrors();
    Repeat repeat = errors.choice("repeat", operation.text("repeat"), Repeat.values());
    errors.throwIfAny();
    if (repeat == null) {
      return null;
    }
    if (list.goalId() != null) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "goal_list.repeat_not_allowed",
          Map.of("listId", list.id().toString()));
    }
    if (dueDate.day() == null) {
      throw new ApiException(HttpStatus.CONFLICT, "item.repeat_without_due_date");
    }
    return repeat;
  }

  /**
   * The Assignee the operation leaves on an Item of {@code list} that had {@code stored}: {@code
   * assigneeId} is a Member's id, or {@code null} for nobody; without the field the stored one
   * stays. Rejected: the field, even {@code null}, on an Item of a List that is not a Todo list
   * ({@code item.list_not_todo}); a Member on a Private list ({@code
   * item.assignee_on_private_list}); an id that names no Member ({@code item.assignee_not_found}).
   * {@code null} on a Private list is accepted and changes nothing: its Items have no Assignee, and
   * the Owner's other device may remove one while the List is being made Private.
   */
  @Nullable
  private UUID assigneeId(Operation operation, @Nullable UUID stored, ListEntity list) {
    if (!carriesTodoField(operation, list, "assigneeId")) {
      return stored;
    }
    UUID assigneeId = operation.uuid("assigneeId");
    if (assigneeId == null) {
      return null;
    }
    if (list.visibility() == Visibility.PRIVATE) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "item.assignee_on_private_list",
          Map.of("listId", list.id().toString()));
    }
    if (members.byId(assigneeId).isEmpty()) {
      throw new ApiException(
          HttpStatus.NOT_FOUND,
          "item.assignee_not_found",
          Map.of("assigneeId", assigneeId.toString()));
    }
    return assigneeId;
  }

  /**
   * Whether the operation carries any of these todo fields (even as {@code null}); one on an Item
   * of a Shopping or Wish list is {@code item.list_not_todo}.
   */
  private static boolean carriesTodoField(Operation operation, ListEntity list, String... fields) {
    if (Arrays.stream(fields).noneMatch(operation::has)) {
      return false;
    }
    if (list.kind() != ListKind.TODO) {
      throw new ApiException(
          HttpStatus.CONFLICT, "item.list_not_todo", Map.of("listId", list.id().toString()));
    }
    return true;
  }

  /** The operation's {@code done}: a boolean, never {@code null}. */
  private static boolean done(Operation operation) {
    Boolean done = operation.bool("done");
    if (done == null) {
      new FieldErrors().add("done", FieldErrors.REQUIRED).throwIfAny();
    }
    return Boolean.TRUE.equals(done);
  }

  /**
   * Items changed since {@code version}. An Item of another Member's Private List is never sent
   * with its content (A1): it comes as a tombstone, like its List, and one of another Member's Goal
   * list not at all.
   */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    List<ItemEntity> changed = items.findByVersionGreaterThan(version);
    return visibleLists.changes(
        memberId,
        changed,
        ItemEntity::listId,
        (item, fields) -> {
          fields.put("listId", item.listId().toString());
          fields.put("text", item.text());
          fields.put("categoryId", item.categoryId() == null ? null : item.categoryId().toString());
          fields.put("description", item.description());
          fields.put("dueDate", item.dueDate().dayText());
          fields.put("dueTime", item.dueDate().timeText());
          fields.put("repeat", item.repeat() == null ? null : item.repeat().name());
          fields.put("assigneeId", Objects.toString(item.assigneeId(), null));
          fields.put("done", item.done());
          fields.put("doneById", item.doneById() == null ? null : item.doneById().toString());
          fields.put("doneAt", item.doneAt() == null ? null : item.doneAt().toString());
          fields.put("typed", item.typed());
          fields.put("creatorId", item.creatorId().toString());
          fields.put("createdAt", item.createdAt().toString());
        });
  }
}
