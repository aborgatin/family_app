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
 * The Links whose page is still to be read ({@code pending_link_preview}, ticket #263): added with
 * the Link, so a restart forgets none, and taken by {@link LinkPreviews}. Also, once, the Links
 * saved before short titles, whose texts are still to be redone (ticket #283): {@code V61} added
 * them.
 */
@Component
class PendingPreviews {

  /** How long after each attempt but the last one that failed the next one is due. */
  private static final List<Duration> PAUSES = List.of(Duration.ofMinutes(1), Duration.ofHours(1));

  private static final int MAX_ATTEMPTS = PAUSES.size() + 1;

  /** For a Link to redo: once its page's tries are over, as many to use what is stored. */
  private static final int MAX_REDO_ATTEMPTS = 2 * MAX_ATTEMPTS;

  /** A Link's page is to be read, once the transaction that says so has committed. */
  record PreviewWanted() {}

  /**
   * The Link whose preview to make now. {@code redo}: the Link was saved before short titles, and
   * what the page doesn't give is made of what is stored; {@code triesOver}: only of that, as the
   * page was tried often enough.
   */
  record Pending(UUID linkId, String address, boolean redo, boolean triesOver) {}

  private record DueRow(UUID linkId, String address, int attempts, boolean redo, boolean deleted) {}

  private final JdbcTemplate jdbc;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  PendingPreviews(JdbcTemplate jdbc, ApplicationEventPublisher events, Clock clock) {
    this.jdbc = jdbc;
    this.events = events;
    this.clock = clock;
  }

  /** Has the new Link's page read. */
  @Transactional(propagation = Propagation.MANDATORY)
  void add(UUID linkId, String address) {
    jdbc.update(
        """
        INSERT INTO pending_link_preview (link_id, address, due_at) VALUES (?, ?, ?)
        """,
        linkId,
        address,
        Timestamp.from(clock.instant()));
    events.publishEvent(new PreviewWanted());
  }

  /**
   * The page longest due, those of new Links first, or empty. The attempt counts from here, so one
   * that takes the app down with it is not repeated forever either; {@link #done} ends them. A Link
   * to redo has more of them, without its page; one that fails them all stays as it is.
   */
  @Transactional
  Optional<Pending> takeDue() {
    while (true) {
      Timestamp now = Timestamp.from(clock.instant());
      List<DueRow> due =
          jdbc.query(
              """
              SELECT p.link_id, p.address, p.attempts, p.redo, l.deleted
              FROM pending_link_preview p JOIN link l ON l.id = p.link_id
              WHERE p.due_at <= ? ORDER BY p.redo, p.due_at, p.link_id LIMIT 1
              FOR UPDATE OF p
              """,
              (rs, row) ->
                  new DueRow(
                      rs.getObject("link_id", UUID.class),
                      rs.getString("address"),
                      rs.getInt("attempts"),
                      rs.getBoolean("redo"),
                      rs.getBoolean("deleted")),
              now);
      if (due.isEmpty()) {
        return Optional.empty();
      }
      DueRow row = due.get(0);
      if (row.deleted() || row.attempts() >= (row.redo() ? MAX_REDO_ATTEMPTS : MAX_ATTEMPTS)) {
        done(row.linkId());
        continue;
      }
      Duration pause = PAUSES.get(Math.min(row.attempts(), PAUSES.size() - 1));
      jdbc.update(
          "UPDATE pending_link_preview SET attempts = attempts + 1, due_at = ? WHERE link_id = ?",
          Timestamp.from(now.toInstant().plus(pause)),
          row.linkId());
      return Optional.of(
          new Pending(row.linkId(), row.address(), row.redo(), row.attempts() >= MAX_ATTEMPTS));
    }
  }

  /** Nothing more to read for the Link. */
  @Transactional
  void done(UUID linkId) {
    jdbc.update("DELETE FROM pending_link_preview WHERE link_id = ?", linkId);
  }
}
