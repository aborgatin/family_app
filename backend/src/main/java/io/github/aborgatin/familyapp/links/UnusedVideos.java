package io.github.aborgatin.familyapp.links;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The videos in the bucket that no Link names ({@code unused_video}, ticket #267): those still
 * being uploaded and those taken from their Link. Written with the Link, so neither a crash nor a
 * failing store leaves one behind; {@link VideoCleaner} deletes them once due.
 */
@Component
class UnusedVideos {

  /** How long after a failed delete the next one is due. */
  private static final Duration PAUSE = Duration.ofHours(1);

  /** A video is due for deletion, once the transaction that says so has committed. */
  record VideoUnused() {}

  private final JdbcTemplate jdbc;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  UnusedVideos(JdbcTemplate jdbc, ApplicationEventPublisher events, Clock clock) {
    this.jdbc = jdbc;
    this.events = events;
    this.clock = clock;
  }

  /** The video's upload begins; at {@code over} no Link can name it any more. */
  @Transactional
  void uploading(UUID videoId, Instant over) {
    put(videoId, over);
  }

  /** A Link names the uploaded video from now on. */
  @Transactional(propagation = Propagation.MANDATORY)
  void used(UUID videoId) {
    if (jdbc.update("DELETE FROM unused_video WHERE video_id = ?", videoId) != 1) {
      throw new IllegalStateException("The video " + videoId + " may be deleted already");
    }
  }

  /** No Link names the video any more: it is deleted soon after the commit. */
  @Transactional
  void add(UUID videoId) {
    put(videoId, clock.instant());
    events.publishEvent(new VideoUnused());
  }

  @Transactional(readOnly = true)
  List<UUID> due() {
    return jdbc.queryForList(
        "SELECT video_id FROM unused_video WHERE due_at <= ? ORDER BY due_at, video_id",
        UUID.class,
        Timestamp.from(clock.instant()));
  }

  /** The video is gone from the bucket. */
  @Transactional
  void deleted(UUID videoId) {
    jdbc.update("DELETE FROM unused_video WHERE video_id = ?", videoId);
  }

  /** The store failed to delete the video: it is due again later. */
  @Transactional
  void tryLater(UUID videoId) {
    put(videoId, clock.instant().plus(PAUSE));
  }

  private void put(UUID videoId, Instant dueAt) {
    jdbc.update(
        """
        INSERT INTO unused_video (video_id, due_at) VALUES (?, ?)
        ON CONFLICT (video_id) DO UPDATE SET due_at = EXCLUDED.due_at
        """,
        videoId,
        Timestamp.from(dueAt));
  }
}
