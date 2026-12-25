package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.downloader.Downloader;
import io.github.aborgatin.familyapp.links.page.Sources;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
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

  private record DueRow(UUID linkId, String address, int attempts, boolean savedBefore) {}

  private final JdbcTemplate jdbc;
  private final ApplicationEventPublisher events;
  private final Clock clock;
  private final Sources sources;
  private final SavedLinksPace pace;

  /** The Link whose page was taken last, until the next is; a restart reads none. */
  @Nullable private volatile UUID beingRead;

  PendingKeptPages(
      JdbcTemplate jdbc,
      ApplicationEventPublisher events,
      Clock clock,
      Sources sources,
      SavedLinksPace pace) {
    this.jdbc = jdbc;
    this.events = events;
    this.clock = clock;
    this.sources = sources;
    this.pace = pace;
  }

  /**
   * Has the Link's page read now: with all its tries, or, when it only waits for its next try, with
   * those it has left. One that is being read stays as it is. That of a Link saved before Kept
   * pages is as any other from now on, with all its tries, also when it waited for the home
   * downloader: nobody was told of those it had.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void add(UUID linkId, String address) {
    Timestamp now = Timestamp.from(clock.instant());
    int added =
        jdbc.update(
            """
            INSERT INTO pending_kept_page (link_id, address, due_at) VALUES (?, ?, ?)
            ON CONFLICT (link_id) DO UPDATE SET attempts = 0, due_at = EXCLUDED.due_at,
              saved_at = NULL, for_home = FALSE, gives_up_at = NULL, takings = 0,
              take_id = NULL, taken_at = NULL, lapses_at = NULL
            WHERE pending_kept_page.saved_at IS NOT NULL
            """,
            linkId,
            address,
            now);
    if (added == 0) {
      // Locked first: were it being taken this moment, `beingRead` says so only after that.
      jdbc.queryForList(
          "SELECT 1 FROM pending_kept_page WHERE link_id = ? FOR UPDATE", Integer.class, linkId);
      if (linkId.equals(beingRead)) {
        return;
      }
      jdbc.update("UPDATE pending_kept_page SET due_at = ? WHERE link_id = ?", now, linkId);
    }
    events.publishEvent(new PageWanted());
  }

  /**
   * The page longest due, or empty; the one taken before is read by now. The attempt counts from
   * here, so one that takes the app down with it is not repeated forever either; {@link #forget}
   * ends them. The Links saved before Kept pages come after all others, the newest first, as {@link
   * SavedLinksPace} allows; those of no known source are passed over.
   */
  @Transactional
  Optional<Pending> takeDue() {
    Timestamp now = Timestamp.from(clock.instant());
    boolean savedBeforeToo = pace.allows(Downloader.SERVER);
    Optional<DueRow> due = longestDue(now, savedBeforeToo);
    while (due.isPresent() && due.get().savedBefore() && !sources.know(due.get().address())) {
      forget(due.get().linkId());
      due = longestDue(now, savedBeforeToo);
    }
    if (due.isPresent() && due.get().savedBefore()) {
      pace.begun(Downloader.SERVER);
    }
    beingRead = due.map(DueRow::linkId).orElse(null);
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

  private Optional<DueRow> longestDue(Timestamp now, boolean savedBeforeToo) {
    return jdbc
        .query(
            """
            SELECT link_id, address, attempts, saved_at IS NOT NULL AS saved_before
            FROM pending_kept_page
            WHERE NOT for_home AND due_at <= ? AND (saved_at IS NULL OR ?)
            ORDER BY %s LIMIT 1 FOR UPDATE
            """
                .formatted(SavedLinksPace.ORDER),
            (row, i) ->
                new DueRow(
                    row.getObject("link_id", UUID.class),
                    row.getString("address"),
                    row.getInt("attempts"),
                    row.getBoolean("saved_before")),
            now,
            savedBeforeToo)
        .stream()
        .findFirst();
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

  /**
   * Whether the Link's page waits for the home downloader, or is being got there; not of a Link
   * saved before Kept pages, which waits without a word.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean isForHome(UUID linkId) {
    return exists(
        "SELECT 1 FROM pending_kept_page WHERE link_id = ? AND for_home AND saved_at IS NULL",
        linkId);
  }

  /** Whether the Link's page is still to be read as that of a Link saved before Kept pages. */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean isSavedBefore(UUID linkId) {
    return exists(
        "SELECT 1 FROM pending_kept_page WHERE link_id = ? AND saved_at IS NOT NULL", linkId);
  }

  /** Whether the Link's page is still to be read. */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean waits(UUID linkId) {
    return exists("SELECT 1 FROM pending_kept_page WHERE link_id = ?", linkId);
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
