package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.sync.SyncedRecord;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * The rows other rows of this module hang on (a Life area for Area ratings, Goals and Habits; a
 * Habit for Check-ins and From-habit Goals), looked up for a write: the two rules every child row
 * shares. Repository-backed only, so no service depends on another to apply them.
 */
abstract class ParentRows<R extends OwnedRow> {

  private final Function<UUID, Optional<R>> find;
  private final String param;

  /**
   * @param find the repository's {@code findById}
   * @param param the {@code goals.not_found} parameter naming the parent, e.g. {@code habitId}
   */
  ParentRows(Function<UUID, Optional<R>> find, String param) {
    this.find = find;
    this.param = param;
  }

  /** The Member's row, deleted or not; another Member's, or none, is {@code goals.not_found}. */
  R visible(UUID id, UUID memberId) {
    return find.apply(id)
        .filter(found -> found.owner().visibleTo(memberId))
        .orElseThrow(() -> Owner.notFound(param, id));
  }

  /**
   * Whether the parent is deleted (or was never there): a child row deleted with it stays deleted,
   * so an upsert restoring the child is {@code ignored}.
   */
  boolean deleted(UUID id) {
    return find.apply(id).map(SyncedRecord::deleted).orElse(true);
  }
}
