package io.github.aborgatin.familyapp.links;

import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Ends the downloader's lost jobs ({@link VideoDownloads#endLost}) while no downloader comes. */
@Component
@ConditionalOnWebApplication
class LostDownloads {

  private final VideoDownloads downloads;
  private final BackgroundLoop loop;

  LostDownloads(VideoDownloads downloads) {
    this.downloads = downloads;
    this.loop = new BackgroundLoop("lost-downloads", downloads::endLost);
  }

  @EventListener(ApplicationReadyEvent.class)
  void start() {
    if (downloads.enabled()) {
      loop.start(Duration.ofMinutes(5), Duration.ofMinutes(5));
    }
  }

  @EventListener(ContextClosedEvent.class)
  void stop() {
    loop.stop();
  }
}
