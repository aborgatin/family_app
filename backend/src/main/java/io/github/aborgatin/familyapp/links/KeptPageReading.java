package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.PendingKeptPages.PageWanted;
import io.github.aborgatin.familyapp.links.PendingKeptPages.Pending;
import io.github.aborgatin.familyapp.links.page.Sources;
import io.github.aborgatin.familyapp.links.page.Sources.Reading;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Reads the waiting Links' pages for their Kept pages (spec #305, ticket #308), as {@link
 * LinkPreviews} does for their previews, on a thread of its own: one at a time, after the commit
 * that asked for it, with no transaction or lock open meanwhile. Off with the previews ({@code
 * links.previews.enabled=false}): the Links then wait.
 */
@Component
@ConditionalOnWebApplication
@ConditionalOnProperty(name = "links.previews.enabled", matchIfMissing = true)
class KeptPageReading {

  private static final Logger log = LoggerFactory.getLogger(KeptPageReading.class);

  private final PendingKeptPages pending;
  private final Sources sources;
  private final KeptPages pages;
  private final PostPictures pictures;
  private final LockedChanges changes;

  private final BackgroundLoop loop;

  KeptPageReading(
      PendingKeptPages pending,
      Sources sources,
      KeptPages pages,
      PostPictures pictures,
      LockedChanges changes) {
    this.pending = pending;
    this.sources = sources;
    this.pages = pages;
    this.pictures = pictures;
    this.changes = changes;
    this.loop = new BackgroundLoop("kept-pages", this::readDue);
  }

  /** Those still waiting when the app stopped, at once; then, every minute, those to try again. */
  @EventListener(ApplicationReadyEvent.class)
  void start() {
    loop.start(Duration.ZERO, Duration.ofMinutes(1));
  }

  @TransactionalEventListener
  void onPageWanted(PageWanted wanted) {
    loop.runSoon();
  }

  /** The page being read is left, and read again after the next start. */
  @EventListener(ContextClosedEvent.class)
  void stop() {
    loop.stop();
  }

  private void readDue() {
    while (!loop.stopped()) {
      Optional<Pending> next = pending.takeDue();
      if (next.isEmpty()) {
        return;
      }
      if (sources.isArticleTurnedOff(next.get().address())) {
        end(next.get(), PageState.FAILED);
        continue;
      }
      Reading reading = next.get().over() ? new Reading.NotNow() : read(next.get());
      if (!loop.stopped()) {
        write(next.get(), reading);
      }
    }
  }

  /** A page that breaks something costs only its own try. */
  private Reading read(Pending page) {
    try {
      return sources.read(page.address());
    } catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
      if (!loop.stopped()) {
        log.warn("Could not read the page of Link {} to keep it", page.linkId(), e);
      }
      return new Reading.NotNow();
    }
  }

  private void write(Pending page, Reading reading) {
    switch (reading) {
      case Reading.Found found -> keep(page, found);
      case Reading.Nothing nothing -> end(page, PageState.NOTHING);
      case Reading.Refused refused -> endIfLast(page);
      case Reading.NotNow notNow -> endIfLast(page);
    }
  }

  /** The pictures are got first, however long they take; a store that fails costs the try. */
  private void keep(Pending page, Reading.Found found) {
    KeptDraft draft;
    try {
      draft = pictures.store(found.content(), loop::stopped);
    } catch (RuntimeException | OutOfMemoryError e) {
      if (!loop.stopped()) {
        log.warn("Could not store the pictures of Link {}", page.linkId(), e);
        endIfLast(page);
      }
      return;
    }
    if (loop.stopped()) {
      return; // The page is read again after the start, and these pictures go once due.
    }
    // The pictures refused here aren't tried here again: they go home at once.
    boolean picturesFromHome = draft.withheld() && !found.mayGoOn() && pages.mayComeFromHome();
    boolean kept = false;
    try {
      kept =
          changes.makeIf(
              () -> {
                boolean stays =
                    pages.keep(page.linkId(), draft, found.mayGoOn() || picturesFromHome);
                if (picturesFromHome) {
                  pages.waitForHome(page.linkId());
                }
                return stays;
              });
    } finally {
      if (!kept) {
        pictures.discard(draft);
      }
    }
    if (found.mayGoOn()) {
      endIfLast(page);
    }
  }

  private void end(Pending page, PageState state) {
    changes.make(() -> pages.end(page.linkId(), state));
  }

  /** Another try comes by itself, unless this was the server's last. */
  private void endIfLast(Pending page) {
    if (page.last()) {
      changes.make(() -> pages.endAfterLastTry(page.linkId()));
    }
  }
}
