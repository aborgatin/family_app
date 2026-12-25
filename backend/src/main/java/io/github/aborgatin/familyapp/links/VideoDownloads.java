package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.links.downloader.Downloader;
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
 * The downloaders' jobs ({@code video_download}, spec #235, ticket #268): which Links' videos are
 * to be got from their source, and what became of it ({@link VideoState}). The app never calls the
 * downloader: it takes a job, says from time to time that it is still at it, and reports a result
 * or uploads the video, each under the id of that taking. A taking lapses {@link #LEASE} after the
 * last word of it; the job can then be taken again, under another id, so what comes late finds no
 * job and changes nothing.
 *
 * <p>The server's downloader tries first. With a home one set up ({@link DownloaderKeys#home},
 * ticket #269), a job the server's was refused or lost waits for that one, which gets no other; its
 * own takings lapse back into the wait until it is over ({@link #WAIT_FOR_HOME}). Either tries a
 * site it had no connection to again ({@link #unreached}), as often as it may take a job.
 *
 * <p>Off without a key ({@link DownloaderKeys#enabled}): no Link becomes a job. A change of a
 * Link's state is a quiet write of the Link, under the {@link SyncLock}: no {@link LinkAdded}, no
 * last used Folder. Whoever locks both takes the {@link SyncLock} before a job's row, as a push
 * does.
 *
 * <p>The Links whose video the app gets itself are no jobs here: {@link PostVideos}.
 */
@Component
class VideoDownloads {

  /** The longest video downloaded without a Member asking. */
  static final Duration MAX_LENGTH = Duration.ofMinutes(10);

  private static final Duration LEASE = Duration.ofMinutes(10);

  /** What one taking may last, whatever the downloader says. */
  private static final Duration LONGEST_TAKING = Duration.ofHours(3);

  private static final int MAX_TAKINGS = 3;

  /** At home a job is lost whenever the laptop is closed over it, so far more often. */
  private static final int MAX_TAKINGS_AT_HOME = 20;

  /**
   * How long a job waits for the home downloader, from when the server's gave it up or the home one
   * last took it.
   */
  private static final Duration WAIT_FOR_HOME = Duration.ofDays(7);

  /** How long a job waits after a taking that didn't reach the site, times its takings so far. */
  private static final Duration TRY_AGAIN = Duration.ofMinutes(10);

  /** How long after it was first taken, or asked for, a job nobody finished has failed. */
  private static final Duration GIVE_UP = Duration.ofDays(1);

  /**
   * A job as the downloader gets it: {@code id} is the taking's, {@code anyLength} lifts a limit.
   */
  record Job(UUID id, String address, boolean anyLength) {}

  private record Running(UUID linkId, @Nullable String state, int takings) {}

  private record Lost(UUID linkId, boolean forHome, boolean over) {}

  private final JdbcTemplate jdbc;
  private final LinkRepository links;
  private final SyncLock lock;
  private final Clock clock;
  private final DownloaderKeys keys;
  private final PostVideos postVideos;

  VideoDownloads(
      JdbcTemplate jdbc,
      LinkRepository links,
      SyncLock lock,
      Clock clock,
      DownloaderKeys keys,
      PostVideos postVideos) {
    this.jdbc = jdbc;
    this.links = links;
    this.lock = lock;
    this.clock = clock;
    this.keys = keys;
    this.postVideos = postVideos;
  }

  boolean enabled() {
    return keys.enabled();
  }

  // For a Member

  /**
   * The Link, new and with an address, has its video got without a Member asking; one the app gets
   * itself comes with its Kept page.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void add(Link link) {
    if (enabled() && !postVideos.isOwn(link)) {
      want(link, false, null);
    }
  }

  /**
   * A Member asks for the video of a Link without one, under the lock: however long it is, unless
   * they try a failed one again, which keeps the limit it had. One under way is left alone.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void ask(Link link) {
    if (postVideos.isOwn(link)) {
      postVideos.ask(link);
      return;
    }
    if (!enabled()) {
      throw new ApiException(HttpStatus.CONFLICT, "link.downloads_off");
    }
    VideoState state = link.videoState();
    if (state == VideoState.CHECKING
        || state == VideoState.DOWNLOADING
        || state == VideoState.WAITING_FOR_HOME) {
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
    postVideos.forget(linkId);
  }

  /** {@link #forget}, for every Link of the Folder. */
  @Transactional(propagation = Propagation.MANDATORY)
  void forgetFolder(UUID folderId) {
    jdbc.update(
        "DELETE FROM video_download WHERE link_id IN (SELECT id FROM link WHERE folder_id = ?)",
        folderId);
    postVideos.forgetFolder(folderId);
  }

  // For a downloader

  /** The job waiting longest for this downloader, now taken, or empty. */
  @Transactional
  Optional<Job> take(Downloader downloader) {
    endLost();
    Instant now = clock.instant();
    return jdbc
        .query(
            """
            UPDATE video_download SET take_id = gen_random_uuid(), taken_at = ?, lapses_at = ?,
              takings = takings + 1, tries_again_at = NULL,
              gives_up_at = CASE WHEN for_home THEN ? ELSE coalesce(gives_up_at, ?) END
            WHERE link_id = (
              SELECT link_id FROM video_download
              WHERE NOT ended AND for_home = ? AND (take_id IS NULL OR lapses_at <= ?)
                AND coalesce(tries_again_at <= ?, TRUE)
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
            Timestamp.from(now.plus(WAIT_FOR_HOME)),
            Timestamp.from(now.plus(GIVE_UP)),
            downloader == Downloader.HOME,
            Timestamp.from(now),
            Timestamp.from(now))
        .stream()
        .findFirst();
  }

  /**
   * The downloader is still at the job, and with {@code video} knows that it is a video, which the
   * Link shows from now on. {@code false}: the job is no longer its, so it may stop.
   */
  @Transactional
  boolean going(Downloader downloader, UUID takeId, boolean video) {
    Optional<Running> job = running(downloader, takeId);
    if (job.isEmpty()) {
      return false;
    }
    if (video && !VideoState.DOWNLOADING.name().equals(job.get().state())) {
      lock.lock();
      if (running(downloader, takeId).isEmpty()) {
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

  /**
   * The job ended without a video; as {@code FAILED} at the server's, it goes on to the home one.
   * One that is no longer the downloader's changes nothing.
   */
  @Transactional
  void ended(Downloader downloader, UUID takeId, VideoState state) {
    if (running(downloader, takeId).isEmpty()) {
      return;
    }
    lock.lock();
    running(downloader, takeId)
        .ifPresent(
            job -> {
              if (state == VideoState.FAILED) {
                failed(downloader, job.linkId());
              } else {
                end(job.linkId(), state);
              }
            });
  }

  /**
   * The downloader had no connection to the site, which says nothing of the video: after a while
   * the same one tries again, unless this was its last taking. One that is no longer the
   * downloader's changes nothing.
   */
  @Transactional
  void unreached(Downloader downloader, UUID takeId) {
    if (running(downloader, takeId).isEmpty()) {
      return;
    }
    lock.lock();
    running(downloader, takeId)
        .ifPresent(
            job -> {
              boolean atHome = downloader == Downloader.HOME;
              if (job.takings() >= (atHome ? MAX_TAKINGS_AT_HOME : MAX_TAKINGS)) {
                failed(downloader, job.linkId());
                return;
              }
              putBack(job.linkId(), clock.instant().plus(TRY_AGAIN.multipliedBy(job.takings())));
              if (atHome) {
                show(job.linkId(), VideoState.WAITING_FOR_HOME);
              }
            });
  }

  /** Whether the job is still the downloader's. */
  @Transactional(readOnly = true)
  boolean isRunning(Downloader downloader, UUID takeId) {
    return running(downloader, takeId).isPresent();
  }

  /** Puts the video on the job's Link, under the lock; {@code false}: nobody wants it any more. */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean arrived(Downloader downloader, UUID takeId, KeptVideo video) {
    Optional<Running> job = running(downloader, takeId);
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
   * Looks after the lost jobs: the downloader died, sleeps or was turned off, and a Link doesn't
   * say for ever that its video is coming. One lost too often, or that nobody finished in time, is
   * over: the server's goes home, the home one's has failed. Before that a home one waits again.
   * Every {@link #take} does it, and {@link LostDownloads} for when none comes.
   */
  @Transactional
  void endLost() {
    if (lost().isEmpty()) {
      return;
    }
    lock.lock();
    for (Lost job : lost()) {
      if (!job.over()) {
        waitForHome(job.linkId());
      } else {
        failed(job.forHome() ? Downloader.HOME : Downloader.SERVER, job.linkId());
      }
    }
  }

  /** The jobs nobody is at that are over, and those taken at home that aren't. */
  private List<Lost> lost() {
    Timestamp now = Timestamp.from(clock.instant());
    return jdbc.query(
        """
        SELECT link_id, for_home, over FROM (
          SELECT link_id, for_home, take_id,
            takings >= CASE WHEN for_home THEN ? ELSE ? END OR coalesce(gives_up_at <= ?, FALSE)
              OR (for_home AND NOT ?) AS over
          FROM video_download
          WHERE NOT ended AND (take_id IS NULL OR lapses_at <= ?)) AS nobodys
        WHERE over OR (for_home AND take_id IS NOT NULL)
        """,
        (row, i) ->
            new Lost(
                row.getObject("link_id", UUID.class),
                row.getBoolean("for_home"),
                row.getBoolean("over")),
        MAX_TAKINGS_AT_HOME,
        MAX_TAKINGS,
        now,
        keys.home(),
        now);
  }

  private Optional<Running> running(Downloader downloader, UUID takeId) {
    return jdbc
        .query(
            """
            SELECT d.link_id, l.video_state, d.takings
            FROM video_download d JOIN link l ON l.id = d.link_id
            WHERE d.take_id = ? AND d.for_home = ? AND d.lapses_at > ?
            """,
            (row, i) ->
                new Running(
                    row.getObject("link_id", UUID.class),
                    row.getString("video_state"),
                    row.getInt("takings")),
            takeId,
            downloader == Downloader.HOME,
            Timestamp.from(clock.instant()))
        .stream()
        .findFirst();
  }

  /** Hands the server's job on to the home downloader, or ends it: there is none, or it's its. */
  private void failed(Downloader downloader, UUID linkId) {
    if (downloader == Downloader.HOME || !keys.home()) {
      end(linkId, VideoState.FAILED);
      return;
    }
    jdbc.update(
        """
        UPDATE video_download SET for_home = TRUE, takings = 0, gives_up_at = ? WHERE link_id = ?
        """,
        Timestamp.from(clock.instant().plus(WAIT_FOR_HOME)),
        linkId);
    waitForHome(linkId);
  }

  private void waitForHome(UUID linkId) {
    putBack(linkId, null);
    show(linkId, VideoState.WAITING_FOR_HOME);
  }

  /** Makes the job nobody's, to be taken again from then on, or at once. */
  private void putBack(UUID linkId, @Nullable Instant triesAgainAt) {
    jdbc.update(
        """
        UPDATE video_download
        SET take_id = NULL, taken_at = NULL, lapses_at = NULL, tries_again_at = ?
        WHERE link_id = ?
        """,
        triesAgainAt == null ? null : Timestamp.from(triesAgainAt),
        linkId);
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
