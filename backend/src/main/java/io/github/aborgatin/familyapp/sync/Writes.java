package io.github.aborgatin.familyapp.sync;

import io.github.aborgatin.familyapp.error.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The sync push for writes the server makes on a Member's behalf (spec #167 "Writes": an
 * Assistant's tool calls). The same push as {@code POST /api/sync/push}: it takes the {@link
 * SyncLock}, applies each write by its table's {@link SyncableTable#apply} rules in order, and the
 * Member's devices get {@code changed} after the commit. Unlike a device's push it is all or
 * nothing: the first rejected write throws its {@link ApiException}, and the caller's transaction
 * (which this joins, or opens) rolls back.
 */
public interface Writes {

  /**
   * Applies the writes as {@code memberId}, through the Assistant {@code via} ({@code null}: none),
   * and returns each one's outcome in order.
   */
  List<Outcome> push(UUID memberId, @Nullable String via, List<Write> writes);

  /**
   * {@link #push}, but the writes send no Notifications ({@link Operation#quiet}): an Assistant
   * import, or an Assistant's dose dated more than a day back (spec #167 "Medical write").
   */
  List<Outcome> pushQuietly(UUID memberId, @Nullable String via, List<Write> writes);
}
