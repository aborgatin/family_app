package io.github.aborgatin.familyapp.links;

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

/** Ends the downloader's lost jobs ({@link VideoDownloads#endLost}) while no downloader comes. */
@Component
@ConditionalOnWebApplication
class LostDownloads {

  private static final Logger log = LoggerFactory.getLogger(LostDownloads.class);

  private final VideoDownloads downloads;

  private final ScheduledExecutorService checker =
      Executors.newSingleThreadScheduledExecutor(
          runnable -> {
            Thread thread = new Thread(runnable, "lost-downloads");
            thread.setDaemon(true);
            return thread;
          });

  LostDownloads(VideoDownloads downloads) {
    this.downloads = downloads;
  }

  @EventListener(ApplicationReadyEvent.class)
  void start() {
    if (downloads.enabled()) {
      var unused = checker.scheduleWithFixedDelay(this::check, 5, 5, TimeUnit.MINUTES);
    }
  }

  @EventListener(ContextClosedEvent.class)
  void stop() {
    checker.shutdownNow();
  }

  private void check() {
    try {
      downloads.endLost();
    } catch (RuntimeException e) { // Thrown on, it would end the schedule.
      log.warn("Could not look for lost downloads", e);
    }
  }
}
