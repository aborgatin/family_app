package io.github.aborgatin.familyapp.links;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Links whose page is still to be read for a Kept page ({@code pending_kept_page}, ticket
 * #308): added with the Link, so a restart forgets none, and taken by {@link KeptPageReading}. A
 * row that is gone means that nobody waits any more: what was read meanwhile is dropped.
 */
@Component
class PendingKeptPages {

  /** How long after each attempt but the last one that failed the next one is due. */
  private static final List<Duration> PAUSES = List.of(Duration.ofMinutes(1), Duration.ofHours(1));

  private static final int MAX_ATTEMPTS = PAUSES.size() + 1;

  /** A Link's page is to be read, once the transaction that says so has committed. */
  record PageWanted() {}

  /**
   * The Link whose page to read now. {@code last}: if it fails, there is no other try; {@code
   * over}: not even this one, as the app was stopped in the middle of the last.
   */
  record Pending(UUID linkId, String address, boolean last, boolean over) {}

  private record DueRow(UUID linkId, String address, int attempts) {}

  private final JdbcTemplate jdbc;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  PendingKeptPages(JdbcTemplate jdbc, ApplicationEventPublisher events, Clock clock) {
    this.jdbc = jdbc;
    this.events = events;
    this.clock = clock;
  }

  /** Has the Link's page read, with all its tries; one waiting already stays as it is. */
  @Transactional(propagation = Propagation.MANDATORY)
  void add(UUID linkId, String address) {
    jdbc.update(
        """
        INSERT INTO pending_kept_page (link_id, address, due_at) VALUES (?, ?, ?)
        ON CONFLICT (link_id) DO NOTHING
        """,
        linkId,
        address,
        Timestamp.from(clock.instant()));
    events.publishEvent(new PageWanted());
  }

  /**
   * The page longest due, or empty. The attempt counts from here, so one that takes the app down
   * with it is not repeated forever either; {@link #forget} ends them.
   */
  @Transactional
  Optional<Pending> takeDue() {
    Timestamp now = Timestamp.from(clock.instant());
    Optional<DueRow> due =
        jdbc
            .query(
                """
                SELECT link_id, address, attempts FROM pending_kept_page
                WHERE due_at <= ? ORDER BY due_at, link_id LIMIT 1 FOR UPDATE
                """,
                (row, i) ->
                    new DueRow(
                        row.getObject("link_id", UUID.class),
                        row.getString("address"),
                        row.getInt("attempts")),
                now)
            .stream()
            .findFirst();
    due.ifPresent(
        row ->
            jdbc.update(
                "UPDATE pending_kept_page SET attempts = attempts + 1, due_at = ? WHERE link_id = ?",
                Timestamp.from(
                    now.toInstant().plus(PAUSES.get(Math.min(row.attempts(), PAUSES.size() - 1)))),
                row.linkId()));
    return due.map(
        row ->
            new Pending(
                row.linkId(),
                row.address(),
                row.attempts() + 1 >= MAX_ATTEMPTS,
                row.attempts() >= MAX_ATTEMPTS));
  }

  /** Nobody waits for the Link's page any more; {@code false}: nobody did. */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean forget(UUID linkId) {
    return jdbc.update("DELETE FROM pending_kept_page WHERE link_id = ?", linkId) > 0;
  }

  /** {@link #forget}, for every Link of the Folder. */
  @Transactional(propagation = Propagation.MANDATORY)
  void forgetFolder(UUID folderId) {
    jdbc.update(
        "DELETE FROM pending_kept_page WHERE link_id IN (SELECT id FROM link WHERE folder_id = ?)",
        folderId);
  }
}
