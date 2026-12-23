package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.links.downloader.DownloaderKeys;
import io.github.aborgatin.familyapp.sync.SyncLock;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The downloader's jobs ({@code video_download}, spec #235, ticket #268): which Links' videos are
 * to be got from their source, and what became of it ({@link VideoState}). The app never calls the
 * downloader: it takes a job, says from time to time that it is still at it, and reports a result
 * or uploads the video, each under the id of that taking. A taking lapses {@link #LEASE} after the
 * last word of it; the job can then be taken again, under another id, so what comes late finds no
 * job and changes nothing.
 *
 * <p>Off without a key ({@link DownloaderKeys#enabled}): no Link becomes a job. A change of a
 * Link's state is a quiet write of the Link, under the {@link SyncLock}: no {@link LinkAdded}, no
 * last used Folder. Whoever locks both takes the {@link SyncLock} before a job's row, as a push
 * does.
 */
@Component
class VideoDownloads {

  /** The longest video downloaded without a Member asking. */
  static final Duration MAX_LENGTH = Duration.ofMinutes(10);

  private static final Duration LEASE = Duration.ofMinutes(10);

  /** What one taking may last, whatever the downloader says. */
  private static final Duration LONGEST_TAKING = Duration.ofHours(3);

  private static final int MAX_TAKINGS = 3;

  /** How long after it was first taken, or asked for, a job nobody finished has failed. */
  private static final Duration GIVE_UP = Duration.ofDays(1);

  /**
   * A job as the downloader gets it: {@code id} is the taking's, {@code anyLength} lifts a limit.
   */
  record Job(UUID id, String address, boolean anyLength) {}

  private record Running(UUID linkId, @Nullable String state) {}

  private final JdbcTemplate jdbc;
  private final LinkRepository links;
  private final SyncLock lock;
  private final Clock clock;
  private final DownloaderKeys keys;

  VideoDownloads(
      JdbcTemplate jdbc, LinkRepository links, SyncLock lock, Clock clock, DownloaderKeys keys) {
    this.jdbc = jdbc;
    this.links = links;
    this.lock = lock;
    this.clock = clock;
    this.keys = keys;
  }

  boolean enabled() {
    return keys.enabled();
  }

  // For a Member

  /**
   * The Link, saved or about to be, has a new address: it is tried from the start, unless a video
   * is kept.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void newAddress(Link link) {
    forget(link.id());
    link.changeVideoState(null);
    if (enabled() && link.video() == null && link.address() != null) {
      want(link, false, null);
    }
  }

  /**
   * A Member asks for the video of a Link without one, under the lock: however long it is, unless
   * they try a failed one again, which keeps the limit it had. One under way is left alone.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void ask(Link link) {
    if (!enabled()) {
      throw new ApiException(HttpStatus.CONFLICT, "link.downloads_off");
    }
    VideoState state = link.videoState();
    if (state == VideoState.CHECKING || state == VideoState.DOWNLOADING) {
      return;
    }
    boolean anyLength =
        state != VideoState.FAILED
            || jdbc.queryForList(
                    "SELECT any_length FROM video_download WHERE link_id = ?",
                    Boolean.class,
                    link.id())
                .contains(true);
    link.changeVideoState(state == VideoState.LONG ? VideoState.DOWNLOADING : VideoState.CHECKING);
    links.saveAndFlush(link);
    want(link, anyLength, clock.instant().plus(GIVE_UP));
  }

  private void want(Link link, boolean anyLength, @Nullable Instant givesUpAt) {
    jdbc.update("DELETE FROM video_download WHERE link_id = ?", link.id());
    jdbc.update(
        """
        INSERT INTO video_download (link_id, address, any_length, wanted_at, gives_up_at)
        VALUES (?, ?, ?, ?, ?)
        """,
        link.id(),
        link.address(),
        anyLength,
        Timestamp.from(clock.instant()),
        givesUpAt == null ? null : Timestamp.from(givesUpAt));
  }

  /**
   * The Link was deleted or has a video: whatever a downloader still says of it changes nothing.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void forget(UUID linkId) {
    jdbc.update("DELETE FROM video_download WHERE link_id = ?", linkId);
  }

  /** {@link #forget}, for every Link of the Folder. */
  @Transactional(propagation = Propagation.MANDATORY)
  void forgetFolder(UUID folderId) {
    jdbc.update(
        "DELETE FROM video_download WHERE link_id IN (SELECT id FROM link WHERE folder_id = ?)",
        folderId);
  }

  // For the downloader

  /** The job waiting longest, now taken, or empty. */
  @Transactional
  Optional<Job> take() {
    endLost();
    Instant now = clock.instant();
    return jdbc
        .query(
            """
            UPDATE video_download SET take_id = gen_random_uuid(), taken_at = ?, lapses_at = ?,
              takings = takings + 1, gives_up_at = coalesce(gives_up_at, ?)
            WHERE link_id = (
              SELECT link_id FROM video_download
              WHERE NOT ended AND (take_id IS NULL OR lapses_at <= ?)
              ORDER BY wanted_at, link_id LIMIT 1 FOR UPDATE SKIP LOCKED)
            RETURNING take_id, address, any_length
            """,
            (row, i) ->
                new Job(
                    row.getObject("take_id", UUID.class),
                    row.getString("address"),
                    row.getBoolean("any_length")),
            Timestamp.from(now),
            Timestamp.from(now.plus(LEASE)),
            Timestamp.from(now.plus(GIVE_UP)),
            Timestamp.from(now))
        .stream()
        .findFirst();
  }

  /**
   * The downloader is still at the job, and with {@code video} knows that it is a video, which the
   * Link shows from now on. {@code false}: the job is no longer its, so it may stop.
   */
  @Transactional
  boolean going(UUID takeId, boolean video) {
    Optional<Running> job = running(takeId);
    if (job.isEmpty()) {
      return false;
    }
    if (video && !VideoState.DOWNLOADING.name().equals(job.get().state())) {
      lock.lock();
      if (running(takeId).isEmpty()) {
        return false;
      }
      show(job.get().linkId(), VideoState.DOWNLOADING);
    }
    Timestamp now = Timestamp.from(clock.instant());
    return jdbc.update(
            """
            UPDATE video_download SET lapses_at = least(?, taken_at + ? * interval '1 second')
            WHERE take_id = ? AND lapses_at > ?
            """,
            Timestamp.from(clock.instant().plus(LEASE)),
            LONGEST_TAKING.toSeconds(),
            takeId,
            now)
        == 1;
  }

  /** The job ended without a video. One that is no longer the downloader's changes nothing. */
  @Transactional
  void ended(UUID takeId, VideoState state) {
    if (running(takeId).isEmpty()) {
      return;
    }
    lock.lock();
    running(takeId).ifPresent(job -> end(job.linkId(), state));
  }

  /** Whether the job is still the downloader's. */
  @Transactional(readOnly = true)
  boolean isRunning(UUID takeId) {
    return running(takeId).isPresent();
  }

  /** Puts the video on the job's Link, under the lock; {@code false}: nobody wants it any more. */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean arrived(UUID takeId, KeptVideo video) {
    Optional<Running> job = running(takeId);
    job.ifPresent(
        running -> {
          Link link = links.findById(running.linkId()).orElseThrow();
          link.changeVideo(video);
          links.saveAndFlush(link);
          forget(link.id());
        });
    return job.isPresent();
  }

  /**
   * Ends as failed the jobs lost too often, and those nobody finished in time: the downloader died
   * or was turned off, and a Link doesn't say for ever that its video is coming. Every {@link
   * #take} does it, and {@link LostDownloads} for when none comes.
   */
  @Transactional
  void endLost() {
    if (!lost().isEmpty()) {
      lock.lock();
      lost().forEach(linkId -> end(linkId, VideoState.FAILED));
    }
  }

  private List<UUID> lost() {
    Timestamp now = Timestamp.from(clock.instant());
    return jdbc.queryForList(
        """
        SELECT link_id FROM video_download
        WHERE NOT ended AND (take_id IS NULL OR lapses_at <= ?)
          AND (takings >= ? OR gives_up_at <= ?)
        """,
        UUID.class,
        now,
        MAX_TAKINGS,
        now);
  }

  private Optional<Running> running(UUID takeId) {
    return jdbc
        .query(
            """
            SELECT d.link_id, l.video_state
            FROM video_download d JOIN link l ON l.id = d.link_id
            WHERE d.take_id = ? AND d.lapses_at > ?
            """,
            (row, i) ->
                new Running(row.getObject("link_id", UUID.class), row.getString("video_state")),
            takeId,
            Timestamp.from(clock.instant()))
        .stream()
        .findFirst();
  }

  private void end(UUID linkId, VideoState state) {
    jdbc.update(
        """
        UPDATE video_download SET ended = TRUE, take_id = NULL, taken_at = NULL, lapses_at = NULL
        WHERE link_id = ?
        """,
        linkId);
    show(linkId, state);
  }

  private void show(UUID linkId, VideoState state) {
    Link link = links.findById(linkId).orElseThrow();
    link.changeVideoState(state);
    links.saveAndFlush(link);
  }
}
