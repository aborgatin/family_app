package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.links.page.KeptContent;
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

  KeptPages(
      KeptPageRepository pages,
      LinkRepository links,
      FolderRepository folders,
      VisibleFolders visibleFolders,
      PendingKeptPages pending,
      Sources sources) {
    this.pages = pages;
    this.links = links;
    this.folders = folders;
    this.visibleFolders = visibleFolders;
    this.pending = pending;
    this.sources = sources;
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
    page.markDeleted();
    pages.saveAndFlush(page);
    pending.forget(page.linkId());
    Link link = linkOf(page.linkId());
    link.changeKept(null);
    links.saveAndFlush(link);
    return Outcome.APPLIED;
  }

  private Link linkOf(UUID linkId) {
    return links.findById(linkId).orElseThrow();
  }

  /** The new Link, not saved yet, says that its page is being kept, when its source is known. */
  void expect(Link link) {
    if (sources.know(link.address())) {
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
   * A Member asks for the Link's page to be read, after its tries are over: with all of them again.
   * One waiting to be read, or kept already, is left alone. {@code link.source_unknown} when the
   * app can't read such an address.
   */
  void ask(Link link) {
    if (!sources.know(link.address())) {
      throw new ApiException(
          HttpStatus.CONFLICT, "link.source_unknown", Map.of("linkId", link.id().toString()));
    }
    if (link.pageState() == PageState.SAVING || link.kept() != null) {
      return;
    }
    link.changePageState(PageState.SAVING);
    links.saveAndFlush(link);
    queue(link);
  }

  /** The Link goes: its Kept page with it, and nobody waits for one any more. */
  void deleteOf(Link link) {
    pending.forget(link.id());
    pages
        .findByLinkIdAndDeletedFalse(link.id())
        .ifPresent(
            page -> {
              page.markDeleted();
              pages.saveAndFlush(page);
            });
  }

  /** {@link #deleteOf}, for every Link of the Folder. */
  void deleteInFolder(UUID folderId) {
    pending.forgetFolder(folderId);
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
   * much already ({@link KeptSummary#improves}): then nothing is written. It takes the place of an
   * older one in the same row. {@code goesOn}: the page is still to be read again, for the rest.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void keep(UUID linkId, KeptContent content, boolean goesOn) {
    if (!(goesOn ? pending.waits(linkId) : pending.forget(linkId))) {
      return;
    }
    Link link = linkOf(linkId);
    KeptSummary summary = KeptSummary.of(content);
    if (summary.improves(link.kept())) {
      KeptPage page =
          pages.findByLinkIdAndDeletedFalse(linkId).orElseGet(() -> new KeptPage(linkId));
      page.replace(content);
      pages.saveAndFlush(page);
      link.changeKept(summary);
      links.saveAndFlush(link);
    }
  }

  /**
   * Reading the Link's page is over without a new Kept page, unless nobody waits for one any more.
   * A Link that has one, whole or not, says nothing of it.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void end(UUID linkId, PageState state) {
    if (pending.forget(linkId)) {
      Link link = linkOf(linkId);
      if (link.kept() == null) {
        link.changePageState(state);
        links.saveAndFlush(link);
      }
    }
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
