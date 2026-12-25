package io.github.aborgatin.familyapp.links;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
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
 * row that is gone means that nobody waits any more: what was read meanwhile is dropped. One the
 * server couldn't get may go on to the home downloader, and is {@link HomePages}' from then on.
 */
@Component
class PendingKeptPages {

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

  /** Has the Link's page read now, with all its tries, however many it had left. */
  @Transactional(propagation = Propagation.MANDATORY)
  void add(UUID linkId, String address) {
    jdbc.update(
        """
        INSERT INTO pending_kept_page (link_id, address, due_at) VALUES (?, ?, ?)
        ON CONFLICT (link_id) DO UPDATE SET attempts = 0, due_at = EXCLUDED.due_at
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
                WHERE NOT for_home AND due_at <= ? ORDER BY due_at, link_id LIMIT 1 FOR UPDATE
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
                Timestamp.from(now.toInstant().plus(PageTries.pauseAfter(row.attempts()))),
                row.linkId()));
    return due.map(
        row ->
            new Pending(
                row.linkId(),
                row.address(),
                row.attempts() + 1 >= PageTries.MAX,
                row.attempts() >= PageTries.MAX));
  }

  /**
   * The page still to be read is the home downloader's from now on, which has {@link
   * Takings#WAIT_FOR_HOME} to take it; {@code false}: nobody waits for it any more.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean sendHome(UUID linkId) {
    Instant now = clock.instant();
    return jdbc.update(
            """
            UPDATE pending_kept_page SET for_home = TRUE, due_at = ?, gives_up_at = ?
            WHERE link_id = ? AND NOT for_home
            """,
            Timestamp.from(now),
            Timestamp.from(now.plus(Takings.WAIT_FOR_HOME)),
            linkId)
        > 0;
  }

  /** Whether the Link's page waits for the home downloader, or is being got there. */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean isForHome(UUID linkId) {
    return exists("SELECT 1 FROM pending_kept_page WHERE link_id = ? AND for_home", linkId);
  }

  /** Whether the Link's page is still to be read. */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean waits(UUID linkId) {
    return exists("SELECT 1 FROM pending_kept_page WHERE link_id = ?", linkId);
  }

  /** Whether the page is still to be read and had its last try here, and no new ones since. */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean isOver(UUID linkId) {
    return exists(
        "SELECT 1 FROM pending_kept_page WHERE link_id = ? AND attempts >= " + PageTries.MAX,
        linkId);
  }

  private boolean exists(String query, UUID linkId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject("SELECT EXISTS (" + query + ")", Boolean.class, linkId));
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
