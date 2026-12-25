package io.github.aborgatin.familyapp.links;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The files of one kind in a bucket that nothing names, in a table of their own: those still being
 * stored and those taken from what named them. Written with that, so neither a crash nor a failing
 * store leaves one behind; {@link UnusedFilesCleaner} deletes them once due.
 */
abstract class UnusedFiles {

  /** How long after a failed delete the next one is due. */
  private static final Duration PAUSE = Duration.ofHours(1);

  /** A file is due for deletion, once the transaction that says so has committed. */
  record FileUnused() {}

  private final String table;
  private final String id;
  private final JdbcTemplate jdbc;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /** {@code id}: the name of the table's column with the file's id. */
  UnusedFiles(
      String table, String id, JdbcTemplate jdbc, ApplicationEventPublisher events, Clock clock) {
    this.table = table;
    this.id = id;
    this.jdbc = jdbc;
    this.events = events;
    this.clock = clock;
  }

  /** Whether something names the file after all: it is not deleted then. */
  abstract boolean isNamed(UUID fileId);

  /** Deletes the file from its bucket; throws when the store fails. */
  abstract void delete(UUID fileId);

  /** Storing the file begins; at {@code over} nothing can come to name it any more. */
  @Transactional
  void uploading(UUID fileId, Instant over) {
    put(fileId, over);
  }

  /** Something names the stored file from now on. */
  @Transactional(propagation = Propagation.MANDATORY)
  void used(UUID fileId) {
    if (jdbc.update("DELETE FROM %s WHERE %s = ?".formatted(table, id), fileId) != 1) {
      throw new IllegalStateException("The file " + fileId + " may be deleted already");
    }
  }

  /** Nothing names the file any more: it is deleted soon after the commit. */
  @Transactional
  void add(UUID fileId) {
    put(fileId, clock.instant());
    events.publishEvent(new FileUnused());
  }

  @Transactional(readOnly = true)
  List<UUID> due() {
    return jdbc.queryForList(
        "SELECT %2$s FROM %1$s WHERE due_at <= ? ORDER BY due_at, %2$s".formatted(table, id),
        UUID.class,
        Timestamp.from(clock.instant()));
  }

  /** The file is gone from the bucket. */
  @Transactional
  void deleted(UUID fileId) {
    jdbc.update("DELETE FROM %s WHERE %s = ?".formatted(table, id), fileId);
  }

  /** The store failed to delete the file: it is due again later. */
  @Transactional
  void tryLater(UUID fileId) {
    put(fileId, clock.instant().plus(PAUSE));
  }

  private void put(UUID fileId, Instant dueAt) {
    jdbc.update(
        """
        INSERT INTO %1$s (%2$s, due_at) VALUES (?, ?)
        ON CONFLICT (%2$s) DO UPDATE SET due_at = EXCLUDED.due_at
        """
            .formatted(table, id),
        fileId,
        Timestamp.from(dueAt));
  }
}
