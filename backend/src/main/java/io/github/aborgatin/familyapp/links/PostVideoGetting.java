package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.links.PostVideos.Pending;
import io.github.aborgatin.familyapp.links.PostVideos.VideoWanted;
import io.github.aborgatin.familyapp.links.page.PageVideo;
import io.github.aborgatin.familyapp.links.page.Sources;
import io.github.aborgatin.familyapp.links.page.Sources.Reading;
import io.github.aborgatin.familyapp.links.preview.VideoFetch;
import io.github.aborgatin.familyapp.links.video.CheckedVideo;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Gets the videos the app gets itself ({@link PostVideos}, ticket #314): one at a time, on a thread
 * of its own, so that a large one holds up no page; from the source's site through {@link
 * VideoFetch} into the store as it arrives ({@link KeptVideos#store}). A failure has another try,
 * as often as a page's. Off with the previews ({@code links.previews.enabled=false}).
 */
@Component
@ConditionalOnWebApplication
@ConditionalOnProperty(name = "links.previews.enabled", matchIfMissing = true)
class PostVideoGetting {

  private static final Logger log = LoggerFactory.getLogger(PostVideoGetting.class);

  private final PostVideos pending;
  private final Sources sources;
  private final VideoFetch fetch;
  private final KeptVideos videos;
  private final LockedChanges changes;

  private final BackgroundLoop loop;

  PostVideoGetting(
      PostVideos pending,
      Sources sources,
      VideoFetch fetch,
      KeptVideos videos,
      LockedChanges changes) {
    this.pending = pending;
    this.sources = sources;
    this.fetch = fetch;
    this.videos = videos;
    this.changes = changes;
    this.loop = new BackgroundLoop("post-videos", this::getDue);
  }

  /** Those still waiting when the app stopped, at once; then, every minute, those to try again. */
  @EventListener(ApplicationReadyEvent.class)
  void start() {
    loop.start(Duration.ZERO, Duration.ofMinutes(1));
  }

  @TransactionalEventListener
  void onVideoWanted(VideoWanted wanted) {
    loop.runSoon();
  }

  @EventListener(ContextClosedEvent.class)
  void stop() {
    loop.stop();
  }

  private void getDue() {
    while (!loop.stopped()) {
      Optional<Pending> next = pending.takeDue();
      if (next.isEmpty()) {
        return;
      }
      getApart(next.get());
    }
  }

  /** A video that breaks something costs only its own try. */
  private void getApart(Pending video) {
    boolean failed = video.over();
    if (!failed) {
      try {
        get(video);
      } catch (ApiException e) { // The file isn't one the app keeps, and won't be.
        boolean tooLarge = e.status() == HttpStatus.PAYLOAD_TOO_LARGE;
        end(video, tooLarge ? VideoState.TOO_LARGE : VideoState.FAILED);
      } catch (IOException e) {
        log.debug("The video of Link {} can't be got now", video.linkId(), e);
        failed = true;
      } catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
        if (!loop.stopped()) {
          log.warn("Could not get the video of Link {}", video.linkId(), e);
        }
        failed = true;
      }
    }
    if (failed && video.last() && !loop.stopped()) {
      end(video, VideoState.FAILED);
    }
  }

  private void get(Pending video) throws IOException {
    Optional<PageVideo> found = find(video);
    if (found.isEmpty()) {
      end(video, VideoState.NOT_VIDEO);
    } else if (changes.makeIf(() -> pending.arriving(video.linkId()))) {
      fetch.get(
          found.get().file(), (file, size) -> keep(video.linkId(), found.get().id(), file, size));
    }
  }

  /**
   * The Link's video at the address its page names now, which is good for some time only; where the
   * page can't be read, as one that came from home, at the address it named before.
   */
  private Optional<PageVideo> find(Pending video) throws IOException {
    Optional<PageVideo> before =
        video.video() == null || video.file() == null
            ? Optional.empty()
            : Optional.of(new PageVideo(video.video(), URI.create(video.file())));
    if (video.fresh() && before.isPresent()) {
      return before;
    }
    try {
      return readAgain(video);
    } catch (IOException e) {
      if (before.isEmpty()) {
        throw e;
      }
      return before;
    }
  }

  /** The Link's video as its page names it now; empty when the page shows none at all. */
  private Optional<PageVideo> readAgain(Pending video) throws IOException {
    return switch (sources.read(video.address())) {
      case Reading.Found found -> {
        List<Optional<PageVideo>> all = found.content().videos();
        if (video.video() == null) {
          if (all.isEmpty() && found.mayGoOn()) {
            throw new IOException("the page was read in part, without a video");
          }
          yield all.stream().findFirst().flatMap(first -> first);
        }
        yield Optional.of(
            all.stream()
                .flatMap(Optional::stream)
                .filter(one -> one.id().equals(video.video()))
                .findFirst()
                .orElseThrow(() -> new IOException("the page is without the video")));
      }
      case Reading.Nothing nothing -> Optional.empty();
      case Reading.Refused refused -> throw new IOException("the page is refused");
      case Reading.NotNow notNow -> throw new IOException("the page can't be read now");
    };
  }

  private void keep(UUID linkId, String id, InputStream file, long size) throws IOException {
    if (size > videos.maxBytes()) {
      throw CheckedVideo.tooLarge(videos.maxBytes());
    }
    videos.store(file, video -> pending.arrived(linkId, id, video));
  }

  private void end(Pending video, VideoState state) {
    changes.make(() -> pending.end(video.linkId(), state));
  }
}
