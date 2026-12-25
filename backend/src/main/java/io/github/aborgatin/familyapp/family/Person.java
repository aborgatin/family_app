package io.github.aborgatin.familyapp.family;

import io.github.aborgatin.familyapp.error.FieldErrors;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * Whose a row is that belongs to one person of the Family: exactly one of a Member and a Child (a
 * Medical card's rows, a Course). The one place of their visibility rule: what is a Member's own is
 * seen only by that Member, what is a Child's by every Member. A row a Member can't see is left out
 * of their pull entirely (no tombstone, like a Mute), and the owning module rejects an operation on
 * it with its own "not found" code.
 */
public record Person(@Nullable UUID memberId, @Nullable UUID childId) {

  /**
   * The person a new row names: exactly one of {@code memberId} and {@code childId}, each an id.
   * Neither is {@code memberId} {@code required}, both {@code childId} {@code value.invalid}, added
   * to {@code errors}; {@code null} when it added any.
   *
   * <p>Whether a named Child is there is the caller's: a sync row for a deleted Child is stored
   * deleted and {@code ignored} (delete wins: the rows pushed with it are ignored too), while an
   * upload of a Document, which answers at once, is {@code medical.not_found}.
   */
  @Nullable
  public static Person of(FieldErrors errors, @Nullable String memberId, @Nullable String childId) {
    UUID member = errors.uuid("memberId", memberId);
    UUID child = errors.uuid("childId", childId);
    if (member == null && child == null && !errors.has("memberId") && !errors.has("childId")) {
      errors.add("memberId", FieldErrors.REQUIRED);
    } else if (member != null && child != null) {
      errors.add("childId", FieldErrors.VALUE_INVALID);
    }
    return errors.has("memberId") || errors.has("childId") ? null : new Person(member, child);
  }

  /** Whether {@code viewer} sees what is this person's. */
  public boolean visibleTo(UUID viewer) {
    return childId != null || viewer.equals(memberId);
  }
}
