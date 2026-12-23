package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.files.LargeEncryptedFiles;
import io.github.aborgatin.familyapp.links.UnusedVideos.VideoUnused;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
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

  private final ScheduledExecutorService cleaner =
      Executors.newSingleThreadScheduledExecutor(
          runnable -> {
            Thread thread = new Thread(runnable, "video-cleaner");
            thread.setDaemon(true);
            return thread;
          });

  VideoCleaner(UnusedVideos unused, LinkRepository links, LargeEncryptedFiles files) {
    this.unused = unused;
    this.links = links;
    this.files = files;
  }

  @EventListener(ApplicationReadyEvent.class)
  void start() {
    var unusedFuture = cleaner.scheduleWithFixedDelay(this::clean, 0, 30, TimeUnit.MINUTES);
  }

  @TransactionalEventListener
  void onVideoUnused(VideoUnused event) {
    if (!cleaner.isShutdown()) {
      cleaner.execute(this::clean);
    }
  }

  @EventListener(ContextClosedEvent.class)
  void stop() {
    cleaner.shutdownNow();
  }

  private void clean() {
    try {
      unused.due().forEach(this::delete);
    } catch (RuntimeException e) { // Thrown on, it would end the schedule.
      log.warn("Could not look for unused videos", e);
    }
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
