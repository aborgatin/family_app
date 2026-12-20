package io.github.aborgatin.familyapp.goals;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

/**
 * The name-based ids of the Goals rows that exist at most once per something (sync.md "Client
 * UUIDs"), as every device makes them ({@code goalsRows.ts}): an Area rating per Life area and
 * month, a Check-in per Habit and day, a Monthly review per Member and month. A write from the
 * server takes the same id as one from the phone, so both are the same row (spec #167 "Ids for
 * writes").
 */
public final class GoalRowIds {

  private GoalRowIds() {}

  /** An Area rating's id: the month ({@code YYYY-MM}) in its Life area's id. */
  public static UUID areaRating(UUID lifeAreaId, YearMonth month) {
    return nameBased(lifeAreaId, month.toString());
  }

  /** A Check-in's id: the day ({@code YYYY-MM-DD}) in its Habit's id. */
  public static UUID checkIn(UUID habitId, LocalDate day) {
    return nameBased(habitId, day.toString());
  }

  /** A Monthly review's id: the month ({@code YYYY-MM}) in its Member's id. */
  public static UUID monthlyReview(UUID memberId, YearMonth month) {
    return nameBased(memberId, month.toString());
  }

  /** The UUID v5 (RFC 9562) of {@code name}, as UTF-8, in {@code namespace}. */
  static UUID nameBased(UUID namespace, String name) {
    MessageDigest sha1;
    try {
      sha1 = MessageDigest.getInstance("SHA-1");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
    sha1.update(
        ByteBuffer.allocate(16)
            .putLong(namespace.getMostSignificantBits())
            .putLong(namespace.getLeastSignificantBits())
            .array());
    byte[] hash = sha1.digest(name.getBytes(StandardCharsets.UTF_8));
    hash[6] = (byte) ((hash[6] & 0x0f) | 0x50); // version 5
    hash[8] = (byte) ((hash[8] & 0x3f) | 0x80); // the RFC variant
    ByteBuffer id = ByteBuffer.wrap(hash, 0, 16);
    return new UUID(id.getLong(), id.getLong());
  }
}
