package io.github.aborgatin.familyapp.notifications.batch;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The pending Batches of Links ({@code pending_link_batch}, {@code pending_link_batch_link}; V46):
 * one per (acting Member, Folder), with the pauses of a List's ({@link PendingBatches}).
 */
@Repository
class PendingLinkBatches {

  /**
   * A Batch taken to be sent: its Links in the order first added, and the Assistant it came through
   * ({@code null}: none of them did).
   */
  record Batch(UUID actorId, UUID folderId, @Nullable String via, List<UUID> linkIds) {}

  /** A due Batch's row, without its Links. */
  private record DueRow(UUID actorId, UUID folderId, @Nullable String via) {}

  private final JdbcTemplate jdbc;

  PendingLinkBatches(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Records an added Link into the Batch of (actor, Folder), starting one when there is none, in
   * the caller's transaction. One added again keeps its place; {@code via} as in {@link
   * PendingBatches#record}.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void record(UUID actorId, UUID folderId, @Nullable String via, UUID linkId, Instant at) {
    Timestamp time = Timestamp.from(at);
    jdbc.update(
        """
        INSERT INTO pending_link_batch (actor_id, folder_id, first_change_at, last_change_at, via)
        VALUES (?, ?, ?, ?, ?)
        ON CONFLICT (actor_id, folder_id) DO UPDATE SET
          last_change_at = EXCLUDED.last_change_at,
          via = COALESCE(EXCLUDED.via, pending_link_batch.via)
        """,
        actorId,
        folderId,
        time,
        time,
        via);
    jdbc.update(
        """
        INSERT INTO pending_link_batch_link (actor_id, folder_id, link_id) VALUES (?, ?, ?)
        ON CONFLICT DO NOTHING
        """,
        actorId,
        folderId,
        linkId);
  }

  /** Takes the Batches due at {@code now} out of the table, as {@link PendingBatches#takeDue}. */
  @Transactional(propagation = Propagation.MANDATORY)
  List<Batch> takeDue(Instant now) {
    List<DueRow> rows =
        jdbc.query(
            """
            SELECT actor_id, folder_id, via FROM pending_link_batch
            WHERE last_change_at <= ? OR first_change_at <= ?
            ORDER BY first_change_at, actor_id, folder_id
            FOR UPDATE SKIP LOCKED
            """,
            (rs, row) ->
                new DueRow(
                    rs.getObject("actor_id", UUID.class),
                    rs.getObject("folder_id", UUID.class),
                    rs.getString("via")),
            Timestamp.from(now.minus(PendingBatches.QUIET)),
            Timestamp.from(now.minus(PendingBatches.LONGEST)));
    List<Batch> due =
        rows.stream()
            .map(row -> new Batch(row.actorId(), row.folderId(), row.via(), linkIds(row)))
            .toList();
    for (Batch batch : due) {
      jdbc.update(
          "DELETE FROM pending_link_batch WHERE actor_id = ? AND folder_id = ?",
          batch.actorId(),
          batch.folderId());
    }
    return due;
  }

  private List<UUID> linkIds(DueRow batch) {
    return jdbc.queryForList(
        """
        SELECT link_id FROM pending_link_batch_link
        WHERE actor_id = ? AND folder_id = ? ORDER BY position
        """,
        UUID.class,
        batch.actorId(),
        batch.folderId());
  }
}
