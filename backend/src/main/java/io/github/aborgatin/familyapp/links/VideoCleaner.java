package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.files.LargeEncryptedFiles;
import io.github.aborgatin.familyapp.links.UnusedVideos.VideoUnused;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Deletes from the bucket the videos no Link names ({@link UnusedVideos}): right after the commit
 * that took one from its Link, and every half an hour those whose upload or delete failed. On a
 * thread of its own, so a Folder of many never holds up the push.
 */
@Component
@ConditionalOnWebApplication
class VideoCleaner {

  private static final Logger log = LoggerFactory.getLogger(VideoCleaner.class);

  private final UnusedVideos unused;
  private final LinkRepository links;
  private final LargeEncryptedFiles files;

  private final BackgroundLoop loop;

  VideoCleaner(UnusedVideos unused, LinkRepository links, LargeEncryptedFiles files) {
    this.unused = unused;
    this.links = links;
    this.files = files;
    this.loop = new BackgroundLoop("video-cleaner", this::clean);
  }

  @EventListener(ApplicationReadyEvent.class)
  void start() {
    loop.start(Duration.ZERO, Duration.ofMinutes(30));
  }

  @TransactionalEventListener
  void onVideoUnused(VideoUnused event) {
    loop.runSoon();
  }

  @EventListener(ContextClosedEvent.class)
  void stop() {
    loop.stop();
  }

  private void clean() {
    unused.due().forEach(this::delete);
  }

  private void delete(UUID videoId) {
    // Never the case while every write goes through UnusedVideos; a lost video can't be undone.
    if (links.findByVideoId(videoId).isEmpty()) {
      try {
        files.delete(KeptVideo.objectKey(videoId));
      } catch (RuntimeException e) {
        log.warn("Could not delete the video {}; it is tried again", videoId, e);
        unused.tryLater(videoId);
        return;
      }
    }
    unused.deleted(videoId);
  }
}
