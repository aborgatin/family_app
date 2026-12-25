package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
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
  private final PostVideos videos;

  KeptPages(
      KeptPageRepository pages,
      LinkRepository links,
      FolderRepository folders,
      VisibleFolders visibleFolders,
      PendingKeptPages pending,
      Sources sources,
      UnusedPostPictures unusedPictures,
      PostVideos videos) {
    this.pages = pages;
    this.links = links;
    this.folders = folders;
    this.visibleFolders = visibleFolders;
    this.pending = pending;
    this.sources = sources;
    this.unusedPictures = unusedPictures;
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

  /** Whether the app can read the Link's page to keep it, as far as its address says. */
  boolean canRead(Link link) {
    return sources.know(link.address());
  }

  /**
   * A Member asks for the Link's page to be read, never tried or after its tries are over, or to
   * have the Kept page there is got again: now, with all its tries, also when the rest of one kept
   * in part was still to be read. While it is {@code SAVING} already nothing changes. {@code
   * link.source_unknown} when the app can't read such an address.
   */
  void ask(Link link) {
    if (!canRead(link)) {
      throw new ApiException(
          HttpStatus.CONFLICT, "link.source_unknown", Map.of("linkId", link.id().toString()));
    }
    if (link.pageState() == PageState.SAVING) {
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
   * Keeps what was read of the Link's page, unless nobody waits for it any more, or the Kept page
   * there is stays ({@link KeptSummary#replaces}): {@code false} then, the draft's pictures are
   * nobody's, and at most the Link says that getting it again failed. It takes the place of an
   * older one in the same row, whose pictures go. One of its videos is the Link's, and got next if
   * need be ({@link PostVideos#found}). {@code mayGoOn}: the page is still to be read again, for
   * the rest.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean keep(UUID linkId, KeptDraft draft, boolean mayGoOn) {
    if (!(mayGoOn ? pending.waits(linkId) : pending.forget(linkId))) {
      return false;
    }
    Link link = linkOf(linkId);
    KeptSummary summary = KeptSummary.of(draft);
    if (!summary.replaces(link.kept(), link.pageState() == PageState.SAVING)) {
      if (!mayGoOn) {
        endWithoutNew(link, PageState.FAILED);
      }
      return false;
    }
    KeptPage page = pages.findByLinkIdAndDeletedFalse(linkId).orElseGet(() -> new KeptPage(linkId));
    page.pictureIds().forEach(unusedPictures::add);
    draft.pictureIds().forEach(unusedPictures::used);
    page.replace(draft.withLinkVideo(videos.found(link, draft.videos())));
    pages.saveAndFlush(page);
    link.changeKept(summary);
    links.saveAndFlush(link);
    return true;
  }

  /** The Link's page was read and has nothing to keep, unless nobody waits for it any more. */
  @Transactional(propagation = Propagation.MANDATORY)
  void endWithNothing(UUID linkId) {
    if (pending.forget(linkId)) {
      endWithoutNew(linkOf(linkId), PageState.NOTHING);
    }
  }

  /**
   * The last try failed, unless nobody waits for the page any more, or a Member asked for it during
   * that try: it has new ones then.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void endAfterLastTry(UUID linkId) {
    if (pending.forgetIfOver(linkId)) {
      endWithoutNew(linkOf(linkId), PageState.FAILED);
    }
  }

  /**
   * A Link that has a Kept page keeps it, and says that getting it again failed, whatever the
   * reason, only when a Member asked for that: of a rest that never came it says nothing.
   */
  private void endWithoutNew(Link link, PageState state) {
    if (link.kept() == null) {
      link.changePageState(state);
    } else if (link.pageState() == PageState.SAVING) {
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
