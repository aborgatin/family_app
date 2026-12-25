package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.page.PageVideo;
import io.github.aborgatin.familyapp.links.page.Sources;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The videos the app gets itself, of the sources that give them ({@link Sources#giveVideos}; {@code
 * post_video}, spec #305, ticket #314): which of a thread's is the Link's, and whether it is still
 * to be got ({@link PostVideoGetting}). What becomes of it shows as a Downloader's ({@link
 * VideoState}). A Link's row stays when that is over: reading its page again gets no video twice,
 * nor one a Member deleted. Each change of a Link is a quiet one, under the {@code SyncLock}.
 */
@Component
class PostVideos {

  /** A video is to be got, once the transaction that says so has committed. */
  record VideoWanted() {}

  /**
   * The Link whose video to get now.
   *
   * @param video which one it is; {@code null}: the first its page has
   * @param file its address, as a page named it last; {@code null}: no page did yet
   * @param fresh the address was just read, so the page needn't be; else only for when it can't be
   * @param last if it fails, there is no other try
   * @param over not even this one, as the app was stopped in the middle of the last
   */
  record Pending(
      UUID linkId,
      String address,
      @Nullable String video,
      @Nullable String file,
      boolean fresh,
      boolean last,
      boolean over) {}

  /** A Link's row: {@code video} may be unknown; {@code due}: it is still to be got. */
  private record Known(@Nullable String video, boolean due) {}

  private record DueRow(
      UUID linkId,
      String address,
      @Nullable String video,
      @Nullable String file,
      int attempts,
      boolean asked) {}

  private final JdbcTemplate jdbc;
  private final LinkRepository links;
  private final Sources sources;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  PostVideos(
      JdbcTemplate jdbc,
      LinkRepository links,
      Sources sources,
      ApplicationEventPublisher events,
      Clock clock) {
    this.jdbc = jdbc;
    this.links = links;
    this.sources = sources;
    this.events = events;
    this.clock = clock;
  }

  /** Whether the Link's video is for the app to get, and not for the Downloader. */
  boolean isOwn(Link link) {
    return sources.giveVideos(link.address());
  }

  /**
   * The Link's page was read and shows these videos: the place among them of the Link's one, or -1.
   * That is the one it had before, else the first. Its address is kept, and it is got from there
   * with all the tries, when the Link has no video and it is new, still to be got, or failed: not
   * one a Member deleted. The Link is changed, not saved. {@code quietly}: it says nothing of a
   * video on its way, nor of one that can't be got, until a Member asks for it.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  int found(Link link, List<Optional<PageVideo>> videos, boolean quietly) {
    if (!isOwn(link)) {
      return videos.isEmpty() ? -1 : 0; // The Downloader brings one only of a post with one.
    }
    Optional<Known> known = known(link.id());
    String before = known.map(Known::video).orElse(null);
    int place = before != null ? placeOf(before, videos) : videos.isEmpty() ? -1 : 0;
    Optional<PageVideo> shown = place < 0 ? Optional.empty() : videos.get(place);
    if (shown.isEmpty()) {
      if (known.isEmpty() && link.video() == null) {
        link.changeVideoState(VideoState.NOT_VIDEO);
      }
      return place;
    }
    boolean wanted =
        link.video() == null
            && (known.isEmpty() || known.get().due() || link.videoState() == VideoState.FAILED);
    keepAddress(link.id(), shown.get());
    if (wanted) {
      jdbc.update(
          "UPDATE post_video SET due_at = ?, attempts = 0 WHERE link_id = ?",
          Timestamp.from(clock.instant()),
          link.id());
      if (!quietly || !isQuiet(link)) {
        link.changeVideoState(VideoState.DOWNLOADING);
      }
      events.publishEvent(new VideoWanted());
    }
    return place;
  }

  private void keepAddress(UUID linkId, PageVideo video) {
    jdbc.update(
        """
        INSERT INTO post_video (link_id, video, file) VALUES (?, ?, ?)
        ON CONFLICT (link_id) DO UPDATE SET video = EXCLUDED.video, file = EXCLUDED.file
        """,
        linkId,
        video.id(),
        video.file().toString());
  }

  private static int placeOf(String video, List<Optional<PageVideo>> videos) {
    return videos.stream().map(one -> one.map(PageVideo::id).orElse("")).toList().indexOf(video);
  }

  private Optional<Known> known(UUID linkId) {
    return jdbc
        .query(
            "SELECT video, due_at IS NOT NULL AS due FROM post_video WHERE link_id = ?",
            (row, i) -> new Known(row.getString("video"), row.getBoolean("due")),
            linkId)
        .stream()
        .findFirst();
  }

  /**
   * A Member asks for the video of a Link without one, under the lock: with all the tries again,
   * the first by the page as it is now. One under way is left alone.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void ask(Link link) {
    if (link.videoState() == VideoState.CHECKING || link.videoState() == VideoState.DOWNLOADING) {
      return;
    }
    link.changeVideoState(VideoState.CHECKING);
    links.saveAndFlush(link);
    jdbc.update(
        """
        INSERT INTO post_video (link_id, due_at) VALUES (?, ?)
        ON CONFLICT (link_id) DO UPDATE SET due_at = EXCLUDED.due_at, attempts = 0
        """,
        link.id(),
        Timestamp.from(clock.instant()));
    events.publishEvent(new VideoWanted());
  }

  /** A Member deleted the Link's video: it doesn't come back when the page is read later. */
  @Transactional(propagation = Propagation.MANDATORY)
  void removed(Link link) {
    if (isOwn(link)) {
      jdbc.update(
          "INSERT INTO post_video (link_id) VALUES (?) ON CONFLICT (link_id) DO NOTHING",
          link.id());
    }
  }

  /** The Link was deleted: what is still got of it is dropped. */
  @Transactional(propagation = Propagation.MANDATORY)
  void forget(UUID linkId) {
    jdbc.update("DELETE FROM post_video WHERE link_id = ?", linkId);
  }

  /** {@link #forget}, for every Link of the Folder. */
  @Transactional(propagation = Propagation.MANDATORY)
  void forgetFolder(UUID folderId) {
    jdbc.update(
        "DELETE FROM post_video WHERE link_id IN (SELECT id FROM link WHERE folder_id = ?)",
        folderId);
  }

  /**
   * The video longest due, or empty; one got quietly only after all others. The try counts from
   * here, as {@link PendingKeptPages#takeDue}.
   */
  @Transactional
  Optional<Pending> takeDue() {
    Timestamp now = Timestamp.from(clock.instant());
    Optional<DueRow> due =
        jdbc
            .query(
                """
                SELECT v.link_id, l.address, v.video, v.file, v.attempts,
                  coalesce(l.video_state = 'CHECKING', FALSE) AS asked
                FROM post_video v JOIN link l ON l.id = v.link_id
                WHERE v.due_at <= ?
                ORDER BY l.video_state IS NULL, v.due_at, v.link_id LIMIT 1 FOR UPDATE OF v
                """,
                (row, i) ->
                    new DueRow(
                        row.getObject("link_id", UUID.class),
                        row.getString("address"),
                        row.getString("video"),
                        row.getString("file"),
                        row.getInt("attempts"),
                        row.getBoolean("asked")),
                now)
            .stream()
            .findFirst();
    due.ifPresent(
        row ->
            jdbc.update(
                "UPDATE post_video SET attempts = attempts + 1, due_at = ? WHERE link_id = ?",
                Timestamp.from(now.toInstant().plus(PageTries.pauseAfter(row.attempts()))),
                row.linkId()));
    return due.map(
        row ->
            new Pending(
                row.linkId(),
                row.address(),
                row.video(),
                row.file(),
                row.attempts() == 0 && !row.asked(),
                PageTries.isLast(row.attempts()),
                PageTries.isOver(row.attempts())));
  }

  /** There is a video, and it begins to arrive; {@code false}: nobody waits for it any more. */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean arriving(UUID linkId) {
    if (!waits(linkId)) {
      return false;
    }
    Link link = links.findById(linkId).orElseThrow();
    if (!isQuiet(link) && link.videoState() != VideoState.DOWNLOADING) {
      link.changeVideoState(VideoState.DOWNLOADING);
      links.saveAndFlush(link);
    }
    return true;
  }

  /**
   * Puts the video, {@code id} at its source, on the Link; {@code false}: nobody waits for it any
   * more.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean arrived(UUID linkId, String id, KeptVideo video) {
    boolean wanted =
        jdbc.update(
                """
                UPDATE post_video SET video = ?, due_at = NULL
                WHERE link_id = ? AND due_at IS NOT NULL AND coalesce(video = ?, TRUE)
                """,
                id,
                linkId,
                id)
            == 1;
    if (wanted) {
      Link link = links.findById(linkId).orElseThrow();
      link.changeVideo(video);
      links.saveAndFlush(link);
    }
    return wanted;
  }

  /**
   * Getting the video is over without one, unless nobody waits for it any more, or it was asked for
   * or its page read again during that try: it has new ones then.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void end(UUID linkId, VideoState state) {
    boolean over =
        jdbc.update(
                """
                UPDATE post_video SET due_at = NULL
                WHERE link_id = ? AND due_at IS NOT NULL AND attempts > 0
                """,
                linkId)
            == 1;
    if (over) {
      Link link = links.findById(linkId).orElseThrow();
      if (!isQuiet(link) || state == VideoState.NOT_VIDEO) {
        link.changeVideoState(state);
        links.saveAndFlush(link);
      }
    }
  }

  /** The Link, whose video is still to be got, says nothing of it ({@link #found}). */
  private static boolean isQuiet(Link link) {
    return link.videoState() == null;
  }

  private boolean waits(UUID linkId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM post_video WHERE link_id = ? AND due_at IS NOT NULL)",
            Boolean.class,
            linkId));
  }
}
