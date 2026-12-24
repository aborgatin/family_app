package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.PendingPreviews.Pending;
import io.github.aborgatin.familyapp.links.PendingPreviews.PreviewWanted;
import io.github.aborgatin.familyapp.links.preview.PagePreviews;
import io.github.aborgatin.familyapp.links.preview.PagePreviews.NotNowException;
import io.github.aborgatin.familyapp.links.preview.PagePreviews.PagePreview;
import io.github.aborgatin.familyapp.links.preview.PageTexts;
import io.github.aborgatin.familyapp.sync.SyncLock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Gives saved Links their page's title, description and picture (spec #235 "Preview", ticket #263).
 * One page is read at a time, on a thread of its own, after the commit that saved the Link: no
 * transaction or lock is open meanwhile. The result is written like any other change of the Link,
 * but quietly: it is no {@link LinkAdded}.
 *
 * <p>The Links saved before short titles are redone the same way, once (ticket #283): Instagram's
 * by their page, or by the stored title when the page gives none or loses the post; others by the
 * stored title alone.
 *
 * <p>{@code links.previews.enabled=false} leaves every page unread: tests and screenshots never
 * call a real site.
 */
@Component
@ConditionalOnWebApplication
@ConditionalOnProperty(name = "links.previews.enabled", matchIfMissing = true)
class LinkPreviews {

  private static final Logger log = LoggerFactory.getLogger(LinkPreviews.class);

  private final PendingPreviews pending;
  private final PagePreviews pages;
  private final LinkPictures pictures;
  private final LinkRepository links;
  private final SyncLock lock;
  private final TransactionTemplate transaction;

  private final BackgroundLoop loop;

  LinkPreviews(
      PendingPreviews pending,
      PagePreviews pages,
      LinkPictures pictures,
      LinkRepository links,
      SyncLock lock,
      TransactionTemplate transaction) {
    this.pending = pending;
    this.pages = pages;
    this.pictures = pictures;
    this.links = links;
    this.lock = lock;
    this.transaction = transaction;
    this.loop = new BackgroundLoop("link-previews", this::readDue);
  }

  /** Those still waiting when the app stopped, at once; then, every minute, those to try again. */
  @EventListener(ApplicationReadyEvent.class)
  void start() {
    loop.start(Duration.ZERO, Duration.ofMinutes(1));
  }

  @TransactionalEventListener
  void onPreviewWanted(PreviewWanted wanted) {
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
      readApart(next.get());
    }
  }

  /** One page that breaks something costs only itself: the next ones are read. */
  private void readApart(Pending page) {
    try {
      read(page);
    } catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
      if (!loop.stopped()) {
        log.warn("Could not read the page of Link {}", page.linkId(), e);
      }
    }
  }

  private void read(Pending page) {
    if (page.redo() && (page.triesOver() || !PageTexts.isInstagram(page.address()))) {
      transaction.executeWithoutResult(status -> write(page, PagePreview.NOTHING, null));
      return;
    }
    PagePreview preview;
    try {
      preview = pages.read(page.address());
    } catch (NotNowException e) {
      log.debug("A Link's page can't be read now", e);
      return;
    }
    if (loop.stopped()) {
      return;
    }
    if (!page.redo() && preview.texts().title() == null && preview.picture() == null) {
      pending.done(page.linkId());
      return;
    }
    UUID pictureId = preview.picture() == null ? null : pictures.store(preview.picture());
    try {
      transaction.executeWithoutResult(status -> write(page, preview, pictureId));
    } finally {
      // The Link is gone by now or keeps its own, or the write failed.
      pictures.deleteUnused(pictureId);
    }
  }

  /** Gives the Link what was read, and ends its row with it: a Link is never redone twice. */
  private void write(Pending page, PagePreview preview, @Nullable UUID pictureId) {
    lock.lock();
    links
        .findById(page.linkId())
        .filter(link -> !link.deleted())
        .ifPresent(
            link -> {
              if (page.redo()) {
                redo(link, page.address(), preview, pictureId);
              } else {
                change(link, preview.texts(), pictureId);
              }
            });
    pending.done(page.linkId());
  }

  /**
   * What wasn't read is made of the stored title, or stays. So is everything when the stored title
   * is a post's and the page read has no post's text but another title, a login page's say: the
   * post would be lost. The texts made take the title's place: made of them again, they would lose
   * the description.
   */
  private void redo(Link link, String address, PagePreview read, @Nullable UUID pictureId) {
    PageTexts stored = PageTexts.of(address, link.pageTitle());
    boolean noTitle = read.texts().title() == null;
    boolean losesPost =
        !noTitle
            && !read.postWithText()
            && PageTexts.isPost(address, link.pageTitle())
            && !read.texts().equals(stored);
    change(
        link,
        noTitle || losesPost ? stored : read.texts(),
        pictureId == null || losesPost ? link.pictureId() : pictureId);
  }

  private void change(Link link, PageTexts texts, @Nullable UUID pictureId) {
    // Stays in the store when the Link keeps it.
    pictures.deleteOnceUnused(link.pictureId());
    link.changePreview(texts, pictureId);
    links.saveAndFlush(link);
  }
}
