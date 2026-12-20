package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.SyncedRecord;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A syncable row of this module, which belongs to one Member ({@link Owner}). Its static helpers
 * are the visibility rule as every {@code SyncableTable} of the module applies it: an operation on
 * another Member's row is {@code goals.not_found}, and a pull leaves another Member's rows out.
 */
interface OwnedRow extends SyncedRecord {

  Owner owner();

  /**
   * The row an operation names, as looked up by its id ({@code found}), empty for an unknown id;
   * another Member's is {@code goals.not_found} with the operation's id as {@code param}.
   */
  static <R extends OwnedRow> Optional<R> ofPusher(
      Optional<R> found, Operation operation, String param) {
    if (found.isPresent() && !found.get().owner().visibleTo(operation.memberId())) {
      throw Owner.notFound(param, operation.id());
    }
    return found;
  }

  /** The rows {@code memberId} sees, for a pull: another Member's are left out, not tombstoned. */
  static <R extends OwnedRow> List<R> visibleTo(List<R> rows, UUID memberId) {
    return rows.stream().filter(row -> row.owner().visibleTo(memberId)).toList();
  }
}
