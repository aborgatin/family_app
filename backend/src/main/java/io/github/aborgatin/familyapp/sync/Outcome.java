package io.github.aborgatin.familyapp.sync;

import java.util.Optional;
import java.util.function.Function;

/**
 * What applying an operation did. A rejection is not an outcome: the table throws an {@code
 * ApiException} instead, and the push reports its {@code {code, params}}.
 */
public enum Outcome {
  /** The operation changed the record, or found it already as the operation would leave it. */
  APPLIED,
  /** Delete wins: the record is deleted, or a delete found nothing to delete. */
  IGNORED;

  /** Applies an upsert to the record, or creates it when {@code existing} is empty. */
  @FunctionalInterface
  public interface Upsert<R extends SyncedRecord> {
    Outcome apply(Operation operation, Optional<R> existing);
  }

  /**
   * The skeleton of {@link SyncableTable#apply}, delete wins: anything on a deleted record, and
   * deleting an unknown one, is {@link #IGNORED}; otherwise a delete goes to {@code delete} and an
   * upsert to {@code upsert} (with the record, or empty to create it). Checks that come first (who
   * may see the record) run before calling it.
   */
  public static <R extends SyncedRecord> Outcome deleteWins(
      Operation operation, Optional<R> existing, Upsert<R> upsert, Function<R, Outcome> delete) {
    if (existing.isPresent() && existing.get().deleted()) {
      return IGNORED;
    }
    return switch (operation.type()) {
      case UPSERT -> upsert.apply(operation, existing);
      case DELETE -> existing.map(delete).orElse(IGNORED);
    };
  }

  /**
   * The skeleton of {@link SyncableTable#apply} for a row with a name-based id (sync.md "Client
   * UUIDs": an Area rating, a Check-in, a Monthly review), which is not delete-wins: its id is
   * derived from what it is, so the same id comes back when the Member rates the month, checks the
   * day in or answers the month again, and a deleted record must be restorable. An upsert goes to
   * {@code upsert} whether the record is deleted or not (with the record, or empty to create it); a
   * delete of a live record to {@code delete}; deleting an unknown or deleted one is {@link
   * #IGNORED}. Whether a record deleted with its parent stays deleted is {@code upsert}'s to check.
   */
  public static <R extends SyncedRecord> Outcome upsertRestores(
      Operation operation, Optional<R> existing, Upsert<R> upsert, Function<R, Outcome> delete) {
    return switch (operation.type()) {
      case UPSERT -> upsert.apply(operation, existing);
      case DELETE -> existing.filter(record -> !record.deleted()).map(delete).orElse(IGNORED);
    };
  }
}
