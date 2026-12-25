package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.UnusedFiles.FileUnused;
import java.time.Duration;
import java.util.List;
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
 * Deletes from the buckets the files nothing names, videos and posts' pictures ({@link
 * UnusedFiles}): right after the commit that took one from its Link, and every half an hour those
 * whose upload or delete failed. On a thread of its own, so a Folder of many never holds up the
 * push.
 */
@Component
@ConditionalOnWebApplication
class UnusedFilesCleaner {

  private static final Logger log = LoggerFactory.getLogger(UnusedFilesCleaner.class);

  private final List<UnusedFiles> kinds;

  private final BackgroundLoop loop;

  UnusedFilesCleaner(List<UnusedFiles> kinds) {
    this.kinds = kinds;
    this.loop = new BackgroundLoop("unused-files-cleaner", this::clean);
  }

  @EventListener(ApplicationReadyEvent.class)
  void start() {
    loop.start(Duration.ZERO, Duration.ofMinutes(30));
  }

  @TransactionalEventListener
  void onFileUnused(FileUnused event) {
    loop.runSoon();
  }

  @EventListener(ContextClosedEvent.class)
  void stop() {
    loop.stop();
  }

  private void clean() {
    for (UnusedFiles unused : kinds) {
      unused.due().forEach(fileId -> delete(unused, fileId));
    }
  }

  private static void delete(UnusedFiles unused, UUID fileId) {
    // Never the case while every write goes through UnusedFiles; a lost file can't be undone.
    if (!unused.isNamed(fileId)) {
      try {
        unused.delete(fileId);
      } catch (RuntimeException e) {
        log.warn("Could not delete the file {}; it is tried again", fileId, e);
        unused.tryLater(fileId);
        return;
      }
    }
    unused.deleted(fileId);
  }
}
