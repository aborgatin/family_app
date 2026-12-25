package io.github.aborgatin.familyapp.links;

import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Ends the downloaders' lost jobs, videos ({@link VideoDownloads#endLost}) and pages ({@link
 * HomePages#endLost}), while no downloader comes. Pages also with the downloads off: some may wait
 * for a home downloader there was.
 */
@Component
@ConditionalOnWebApplication
class LostDownloads {

  private final BackgroundLoop loop;

  LostDownloads(VideoDownloads downloads, HomePages pages) {
    this.loop =
        new BackgroundLoop(
            "lost-downloads",
            () -> {
              if (downloads.enabled()) {
                downloads.endLost();
              }
              pages.endLost();
            });
  }

  @EventListener(ApplicationReadyEvent.class)
  void start() {
    loop.start(Duration.ofMinutes(5), Duration.ofMinutes(5));
  }

  @EventListener(ContextClosedEvent.class)
  void stop() {
    loop.stop();
  }
}
