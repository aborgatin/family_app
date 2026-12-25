package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.downloader.DownloaderKeys;
import io.github.aborgatin.familyapp.sync.SyncLock;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The pages to be kept that wait for the home downloader (spec #305, ticket #317), as {@link
 * VideoDownloads} has the videos: rows of {@code pending_kept_page} the server's own tries didn't
 * get ({@link KeptPages#giveUpHere}). Each taking has an id, under which alone the job goes on and
 * ends, until it lapses ({@link Takings}); one that lapsed is given out again. What it means for
 * the Link is {@link KeptPages}'; whoever locks both takes the {@link SyncLock} before a job's row.
 */
@Component
class HomePages {

  /** A job just taken: {@code id} is the taking's. */
  record Taken(UUID id, String address) {}

  private record Given(Taken job, boolean savedBefore) {}

  private record Running(UUID linkId, int takings) {}

  private final JdbcTemplate jdbc;
  private final KeptPages pages;
  private final SyncLock lock;
  private final Clock clock;
  private final DownloaderKeys keys;
  private final SavedLinksPace pace;

  HomePages(
      JdbcTemplate jdbc,
      KeptPages pages,
      SyncLock lock,
      Clock clock,
      DownloaderKeys keys,
      SavedLinksPace pace) {
    this.jdbc = jdbc;
    this.pages = pages;
    this.lock = lock;
    this.clock = clock;
    this.keys = keys;
    this.pace = pace;
  }

  /**
   * The job waiting longest, now taken, or empty. Those of Links saved before Kept pages come after
   * all others, the newest first, as {@link SavedLinksPace} allows.
   */
  @Transactional
  Optional<Taken> take() {
    endLost();
    Instant now = clock.instant();
    Optional<Given> given =
        jdbc
            .query(
                """
            UPDATE pending_kept_page SET take_id = gen_random_uuid(), taken_at = ?, lapses_at = ?,
              takings = takings + 1, gives_up_at = ?
            WHERE link_id = (
              SELECT link_id FROM pending_kept_page
              WHERE for_home AND due_at <= ? AND (take_id IS NULL OR lapses_at <= ?)
                AND (saved_at IS NULL OR ?)
              ORDER BY saved_at DESC NULLS FIRST, due_at, link_id LIMIT 1 FOR UPDATE SKIP LOCKED)
            RETURNING take_id, address, saved_at IS NOT NULL AS saved_before
            """,
                (row, i) ->
                    new Given(
                        new Taken(row.getObject("take_id", UUID.class), row.getString("address")),
                        row.getBoolean("saved_before")),
                Timestamp.from(now),
                Timestamp.from(now.plus(Takings.LEASE)),
                Timestamp.from(now.plus(Takings.WAIT_FOR_HOME)),
                Timestamp.from(now),
                Timestamp.from(now),
                pace.allows(true))
            .stream()
            .findFirst();
    if (given.isPresent() && given.get().savedBefore()) {
      pace.begun(true);
    }
    return given.map(Given::job);
  }

  /** The downloader is still at the job; {@code false}: it is no longer its. */
  @Transactional
  boolean going(UUID takeId) {
    Instant now = clock.instant();
    return jdbc.update(
            """
            UPDATE pending_kept_page
            SET lapses_at = least(?, taken_at + ? * interval '1 second')
            WHERE take_id = ? AND lapses_at > ?
            """,
            Timestamp.from(now.plus(Takings.LEASE)),
            Takings.LONGEST.toSeconds(),
            takeId,
            Timestamp.from(now))
        == 1;
  }

  /**
   * Keeps what was read, as {@link KeptPages#keep}; the job is over unless {@code mayGoOn}. {@code
   * false}, also when it is no longer the downloader's: the draft's pictures are nobody's.
   */
  @Transactional
  boolean keep(UUID takeId, KeptDraft draft, boolean mayGoOn) {
    lock.lock();
    return running(takeId).map(job -> pages.keep(job.linkId(), draft, mayGoOn)).orElse(false);
  }

  /** The job ended without a Kept page, or without the rest of one. */
  @Transactional
  void end(UUID takeId, PageState state) {
    lock.lock();
    running(takeId).ifPresent(job -> pages.end(job.linkId(), state));
  }

  /**
   * The site gave no answer: after a while it is asked again, unless this was the last taking.
   * {@code false} then.
   */
  @Transactional
  boolean again(UUID takeId) {
    lock.lock();
    Optional<Running> job = running(takeId);
    if (job.isPresent() && job.get().takings() >= Takings.MAX_AT_HOME) {
      pages.end(job.get().linkId(), PageState.FAILED);
      return false;
    }
    job.ifPresent(
        running ->
            jdbc.update(
                """
                UPDATE pending_kept_page
                SET take_id = NULL, taken_at = NULL, lapses_at = NULL, due_at = ?
                WHERE link_id = ?
                """,
                Timestamp.from(
                    clock.instant().plus(Takings.TRY_AGAIN.multipliedBy(running.takings()))),
                running.linkId()));
    return true;
  }

  /**
   * Ends the jobs nobody is at that were lost too often, or that nobody took in time, or whose home
   * downloader was turned off. Every {@link #take} does it, and {@link LostDownloads} for when none
   * comes.
   */
  @Transactional
  void endLost() {
    if (over().isEmpty()) {
      return;
    }
    lock.lock();
    over().forEach(linkId -> pages.end(linkId, PageState.FAILED));
  }

  private List<UUID> over() {
    Timestamp now = Timestamp.from(clock.instant());
    return jdbc.queryForList(
        """
        SELECT link_id FROM pending_kept_page
        WHERE for_home AND (take_id IS NULL OR lapses_at <= ?)
          AND (takings >= ? OR gives_up_at <= ? OR NOT ?)
        """,
        UUID.class,
        now,
        Takings.MAX_AT_HOME,
        now,
        keys.home());
  }

  private Optional<Running> running(UUID takeId) {
    return jdbc
        .query(
            """
            SELECT link_id, takings FROM pending_kept_page WHERE take_id = ? AND lapses_at > ?
            """,
            (row, i) -> new Running(row.getObject("link_id", UUID.class), row.getInt("takings")),
            takeId,
            Timestamp.from(clock.instant()))
        .stream()
        .findFirst();
  }
}
