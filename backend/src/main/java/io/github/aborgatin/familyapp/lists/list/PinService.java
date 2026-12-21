package io.github.aborgatin.familyapp.lists.list;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.family.MemberJoined;
import io.github.aborgatin.familyapp.lists.ListKind;
import io.github.aborgatin.familyapp.lists.Visibility;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** The {@code pin} table of the sync push and pull (spec #13 "Pin", ticket #214). */
@Service
class PinService implements SyncableTable {

  private final PinRepository pins;
  private final ListRepository lists;

  PinService(PinRepository pins, ListRepository lists) {
    this.pins = pins;
    this.lists = lists;
  }

  @Override
  public String name() {
    return "pin";
  }

  /**
   * An upsert of an unknown id pins the List it carries ({@code listId} required) for the pushing
   * Member: any List they see, their own Private ones, Child lists and Goal lists included ({@code
   * list.not_found} otherwise, A1). A Pin never changes: an upsert of a known one changes nothing.
   * A delete unpins. Delete wins: anything on a deleted Pin, pinning a deleted List, and deleting
   * an unknown Pin, is ignored. Another Member's Pin is treated as unknown: {@code pin.not_found}.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<PinEntity> existing = pins.findById(operation.id());
    if (existing.isPresent() && !existing.get().memberId().equals(operation.memberId())) {
      throw new ApiException(
          HttpStatus.NOT_FOUND, "pin.not_found", Map.of("pinId", operation.id().toString()));
    }
    return Outcome.deleteWins(operation, existing, this::upsert, this::delete);
  }

  private Outcome upsert(Operation operation, Optional<PinEntity> existing) {
    if (existing.isPresent()) {
      return Outcome.APPLIED;
    }
    FieldErrors errors = new FieldErrors();
    UUID listId = errors.requiredUuid("listId", operation.text("listId"));
    errors.throwIfAny();
    Optional<ListEntity> list = lists.findById(listId);
    if (list.isPresent() && list.get().deleted()) {
      // The List was deleted meanwhile, and its Pins with it: delete wins.
      return Outcome.IGNORED;
    }
    if (list.isEmpty() || !list.get().visibleTo(operation.memberId())) {
      throw ListEntity.notFound(listId);
    }
    pins.saveAndFlush(new PinEntity(operation.id(), listId, operation.memberId()));
    return Outcome.APPLIED;
  }

  private Outcome delete(PinEntity pin) {
    pin.markDeleted();
    pins.saveAndFlush(pin);
    return Outcome.APPLIED;
  }

  /**
   * A List deleted takes its Pins, everyone's, in the operation that deletes it (called by {@code
   * ListService}). A List made Private keeps them: the other Member's client hides such a Pin until
   * the List is Shared again.
   */
  void listDeleted(UUID listId) {
    pins.markDeletedOfList(listId);
  }

  /**
   * The first Member's starting Pins: the Default Shopping lists, in the bootstrap transaction
   * (called by {@code ShoppingListDefaults}).
   */
  void pinForFirstMember(UUID memberId, List<UUID> listIds) {
    listIds.forEach(listId -> startingPin(listId, memberId));
  }

  /**
   * A Member who joins by Invite starts with every Shared shopping list with no Child pinned, as
   * the migration pinned them for the Members already there ({@code V43__pin.sql}, whose rule this
   * repeats: a migration can't call it), in the registration transaction.
   */
  @EventListener
  void onMemberJoined(MemberJoined event) {
    lists.findByDeletedFalse().stream()
        .filter(list -> list.kind() == ListKind.SHOPPING)
        .filter(list -> list.visibility() == Visibility.SHARED)
        .filter(list -> list.childId() == null)
        .forEach(list -> startingPin(list.id(), event.memberId()));
  }

  /** A starting Pin, made by the server, so its id is made here (S3). */
  private void startingPin(UUID listId, UUID memberId) {
    pins.saveAndFlush(new PinEntity(UUID.randomUUID(), listId, memberId));
  }

  /** Only the Member's own Pins: another Member's are left out, not even sent as tombstones. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        pins.findByVersionGreaterThan(version).stream()
            .filter(pin -> pin.memberId().equals(memberId))
            .toList(),
        (pin, fields) -> fields.put("listId", pin.listId()));
  }
}
