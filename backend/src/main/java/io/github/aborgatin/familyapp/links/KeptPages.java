package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.links.downloader.DownloaderKeys;
import io.github.aborgatin.familyapp.links.page.Sources;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Links' Kept pages: the {@code kept_page} table of the sync push and pull, and what the Link
 * says of its own ({@link PageState}, {@link KeptSummary}; spec #305, ticket #308). Every change is
 * a quiet one of the Link, under the {@code SyncLock}: no {@link LinkAdded}, no last used Folder.
 */
@Service
class KeptPages implements SyncableTable {

  private final KeptPageRepository pages;
  private final LinkRepository links;
  private final FolderRepository folders;
  private final VisibleFolders visibleFolders;
  private final PendingKeptPages pending;
  private final Sources sources;
  private final UnusedPostPictures unusedPictures;
  private final DownloaderKeys downloaders;
  private final PostVideos videos;

  KeptPages(
      KeptPageRepository pages,
      LinkRepository links,
      FolderRepository folders,
      VisibleFolders visibleFolders,
      PendingKeptPages pending,
      Sources sources,
      UnusedPostPictures unusedPictures,
      DownloaderKeys downloaders,
      PostVideos videos) {
    this.pages = pages;
    this.links = links;
    this.folders = folders;
    this.visibleFolders = visibleFolders;
    this.pending = pending;
    this.sources = sources;
    this.unusedPictures = unusedPictures;
    this.downloaders = downloaders;
    this.videos = videos;
  }

  @Override
  public String name() {
    return "kept_page";
  }

  /**
   * Only a delete, which any Member who sees the Link may do: it takes the Kept page alone, for
   * everyone, and one being read is not kept either. The server writes the rest ({@code
   * sync.read_only}). Of a Link in another Member's Private Folder it is {@code folder.not_found}
   * (A1).
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<KeptPage> existing = pages.findById(operation.id());
    existing
        .filter(page -> !page.deleted())
        .map(page -> linkOf(page.linkId()))
        .ifPresent(link -> visibleFolders.find(link.folderId(), operation.memberId()));
    return Outcome.deleteWins(
        operation, existing, (upsert, page) -> SyncableTable.super.apply(upsert), this::delete);
  }

  private Outcome delete(KeptPage page) {
    drop(page);
    pending.forget(page.linkId());
    Link link = linkOf(page.linkId());
    link.changeKept(null);
    links.saveAndFlush(link);
    return Outcome.APPLIED;
  }

  /** The Kept page goes, its pictures with it. */
  private void drop(KeptPage page) {
    page.markDeleted();
    pages.saveAndFlush(page);
    page.pictureIds().forEach(unusedPictures::add);
  }

  private Link linkOf(UUID linkId) {
    return links.findById(linkId).orElseThrow();
  }

  /** The new Link, not saved yet, says that its page is being kept, when its source is known. */
  void expect(Link link) {
    if (canRead(link)) {
      link.changePageState(PageState.SAVING);
    }
  }

  /** Has the page read of a Link that says so ({@link #expect}); it is saved by now. */
  @Transactional(propagation = Propagation.MANDATORY)
  void queue(Link link) {
    if (link.pageState() == PageState.SAVING) {
      pending.add(link.id(), Objects.requireNonNull(link.address()));
    }
  }

  /**
   * Whether the app can read the Link's page to keep it, as far as its address says; not of an
   * article, which is read only when asked for ({@link #ask}).
   */
  boolean canRead(Link link) {
    return sources.know(link.address());
  }

  /**
   * A Member asks for the Link's page to be read, never tried, after its tries are over, or to have
   * the Kept page there is got again, with all its tries. One kept in part, still to be read for
   * its rest, has the next of those it has left now ({@link PendingKeptPages#add}); any other asked
   * for already is left alone, and so is one that waits for the home downloader. Of a site that is
   * no source it is an article, while the trial is on ({@link Sources#mayHaveArticle}). {@code
   * link.source_unknown} when the app can't read such an address.
   */
  void ask(Link link) {
    if (!canRead(link) && !sources.mayHaveArticle(link.address())) {
      throw new ApiException(
          HttpStatus.CONFLICT, "link.source_unknown", Map.of("linkId", link.id().toString()));
    }
    if (pending.isForHome(link.id())) {
      return;
    }
    boolean inPart = link.kept() != null && link.kept().incomplete();
    if (link.pageState() == PageState.SAVING && !inPart) {
      return;
    }
    link.changePageState(PageState.SAVING);
    links.saveAndFlush(link);
    queue(link);
  }

  /** The Link goes: its Kept page with it, and nobody waits for one any more. */
  void deleteOf(Link link) {
    pending.forget(link.id());
    pages.findByLinkIdAndDeletedFalse(link.id()).ifPresent(this::drop);
  }

  /** {@link #deleteOf}, for every Link of the Folder. */
  void deleteInFolder(UUID folderId) {
    pending.forgetFolder(folderId);
    pages.pictureIdsInFolder(folderId).forEach(unusedPictures::add);
    pages.markDeletedInFolder(folderId);
  }

  /** Other Members see the Folder's Links from now on, or no longer do. */
  void visibilityChanged(UUID folderId) {
    pages.bumpVersionsInFolder(folderId);
  }

  /** The Link, saved in another Folder, may be seen by others than before. */
  void moved(UUID linkId) {
    pages.bumpVersionOf(linkId);
  }

  /**
   * Keeps what was read of the Link's page, unless nobody waits for it any more, or the Link has as
   * much already ({@link KeptSummary#improves}): {@code false} then, the draft's pictures are
   * nobody's, and at most the Link says that getting it again failed. It takes the place of an
   * older one in the same row, whose pictures go. One of its videos is the Link's, and got next if
   * need be ({@link PostVideos#found}). {@code mayGoOn}: the page is still to be read again, for
   * the rest.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean keep(UUID linkId, KeptDraft draft, boolean mayGoOn) {
    boolean quietly = pending.isSavedBefore(linkId);
    if (!(mayGoOn ? pending.waits(linkId) : pending.forget(linkId))) {
      return false;
    }
    Link link = linkOf(linkId);
    KeptSummary summary = KeptSummary.of(draft);
    if (!summary.improves(link.kept())) {
      if (!mayGoOn) {
        endWithoutNew(link, PageState.FAILED);
      }
      return false;
    }
    KeptPage page = pages.findByLinkIdAndDeletedFalse(linkId).orElseGet(() -> new KeptPage(linkId));
    page.pictureIds().forEach(unusedPictures::add);
    draft.pictureIds().forEach(unusedPictures::used);
    page.replace(draft.withLinkVideo(videos.found(link, draft.videos(), quietly)));
    pages.saveAndFlush(page);
    link.changeKept(summary);
    links.saveAndFlush(link);
    return true;
  }

  /** Whether the trial of keeping articles is on (ticket #319). */
  boolean keepsArticles() {
    return sources.keepArticles();
  }

  /** Whether what the server is refused may still come: there is a home downloader. */
  boolean mayComeFromHome() {
    return downloaders.home();
  }

  /**
   * The server's tries of the Link's page are over: it waits for the home downloader, if one is set
   * up, and else has failed. The Link says so only when it said that it is being kept: not of a
   * rest that waits there, nor when it was saved before Kept pages.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void giveUpHere(UUID linkId) {
    if (!mayComeFromHome()) {
      end(linkId, PageState.FAILED);
    } else if (pending.sendHome(linkId)) {
      Link link = linkOf(linkId);
      if (link.pageState() == PageState.SAVING) {
        link.changePageState(PageState.WAITING_FOR_HOME);
        links.saveAndFlush(link);
      }
    }
  }

  /**
   * Reading the Link's page is over without a new Kept page, unless nobody waits for one any more.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void end(UUID linkId, PageState state) {
    if (pending.forget(linkId)) {
      endWithoutNew(linkOf(linkId), state);
    }
  }

  /**
   * A Link that has a Kept page keeps it, and says that getting it again failed, whatever the
   * reason. A failure shows only when the Link said that its page is on the way: not of a rest that
   * never came, nor of a Link saved before Kept pages.
   */
  private void endWithoutNew(Link link, PageState state) {
    if (link.kept() == null && state == PageState.NOTHING) {
      link.changePageState(PageState.NOTHING);
    } else if (link.pageState() == PageState.SAVING
        || link.pageState() == PageState.WAITING_FOR_HOME) {
      link.changePageState(PageState.FAILED);
    } else {
      return;
    }
    links.saveAndFlush(link);
  }

  /** Kept pages changed since {@code version}, each seen as its Link is (A1). */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    List<KeptPage> changed = pages.findByVersionGreaterThan(version);
    Map<UUID, UUID> folderIds =
        links.findByIdInAndDeletedFalse(changed.stream().map(KeptPage::linkId).toList()).stream()
            .collect(Collectors.toMap(Link::id, Link::folderId));
    Map<UUID, Folder> foldersById =
        folders.findAllById(Set.copyOf(folderIds.values())).stream()
            .collect(Collectors.toMap(Folder::id, Function.identity()));
    return SyncRow.changes(
        changed,
        page -> {
          UUID folderId = folderIds.get(page.linkId());
          return folderId != null && foldersById.get(folderId).visibleTo(memberId);
        },
        (page, fields) -> {
          fields.put("linkId", page.linkId().toString());
          fields.put("author", page.author());
          fields.put("parts", page.parts());
        });
  }
}
