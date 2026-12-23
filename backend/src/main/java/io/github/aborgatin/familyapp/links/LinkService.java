package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** The {@code link} table of the sync push and pull (spec #235, ticket #262). */
@Service
class LinkService implements SyncableTable {

  private final LinkRepository links;
  private final FolderRepository folders;
  private final VisibleFolders visibleFolders;
  private final LastFolderService lastFolders;
  private final PendingPreviews previews;
  private final LinkPictures pictures;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  LinkService(
      LinkRepository links,
      FolderRepository folders,
      VisibleFolders visibleFolders,
      LastFolderService lastFolders,
      PendingPreviews previews,
      LinkPictures pictures,
      ApplicationEventPublisher events,
      Clock clock) {
    this.links = links;
    this.folders = folders;
    this.visibleFolders = visibleFolders;
    this.lastFolders = lastFolders;
    this.previews = previews;
    this.pictures = pictures;
    this.events = events;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "link";
  }

  /**
   * An upsert saves the Link ({@code folderId} and {@code address} required; the pushing Member
   * becomes the Creator) or changes the fields it carries; {@code folderId} moves it. A delete
   * soft-deletes. A new address, on either, has its page read later ({@link LinkPreviews}). Delete
   * wins, also over saving into a deleted Folder. A Link in another Member's Private Folder, and
   * such a Folder, are {@code folder.not_found} (A1).
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<Link> existing = links.findById(operation.id());
    Optional<Folder> folder =
        existing
            .filter(link -> !link.deleted())
            .map(link -> visibleFolders.find(link.folderId(), operation.memberId()));
    return Outcome.deleteWins(
        operation,
        existing,
        (upsert, link) ->
            link.isPresent() ? change(upsert, link.get(), folder.orElseThrow()) : create(upsert),
        this::delete);
  }

  private Outcome create(Operation operation) {
    Folder folder = visibleFolders.find(folderId(operation), operation.memberId());
    if (folder.deleted()) {
      return Outcome.IGNORED;
    }
    LinkDetails details = LinkDetails.after(operation, null);
    links.saveAndFlush(
        new Link(operation.id(), folder.id(), operation.memberId(), clock.instant(), details));
    previews.add(operation.id(), details.address());
    if (operation.via() == null) {
      lastFolders.savedInto(folder.id(), operation.memberId());
    }
    added(operation, folder);
    return Outcome.APPLIED;
  }

  private Outcome change(Operation operation, Link link, Folder from) {
    Folder to = operation.has("folderId") ? target(operation, link, from) : from;
    LinkDetails details = LinkDetails.after(operation, link);
    boolean anotherPage = !details.address().equals(link.address());
    link.replace(details);
    link.moveTo(to.id());
    if (anotherPage) {
      pictures.deleteOnceUnused(link.pictureId());
      link.changePreview(null, null);
      previews.add(link.id(), details.address());
    }
    links.saveAndFlush(link);
    if (from.isPrivate() && !to.id().equals(from.id())) {
      added(operation, to);
    }
    return Outcome.APPLIED;
  }

  /**
   * The Folder the operation moves {@code link} to: one the Member sees that is still there ({@code
   * folder.not_found} otherwise, a deleted one too: ignoring the move would make the device drop a
   * Link that is alive). Another Member's Link never goes from a Shared Folder into a Private one,
   * where its Creator would lose it ({@code link.creator_only_to_private}).
   */
  private Folder target(Operation operation, Link link, Folder from) {
    UUID folderId = folderId(operation);
    if (folderId.equals(from.id())) {
      return from;
    }
    Folder to = visibleFolders.find(folderId, operation.memberId());
    if (to.deleted()) {
      throw Folder.notFound(folderId);
    }
    if (!from.isPrivate() && to.isPrivate() && !link.creatorId().equals(operation.memberId())) {
      throw new ApiException(
          HttpStatus.FORBIDDEN,
          "link.creator_only_to_private",
          Map.of("linkId", link.id().toString(), "folderId", folderId.toString()));
    }
    return to;
  }

  private void added(Operation operation, Folder folder) {
    if (!operation.quiet()) {
      events.publishEvent(
          new LinkAdded(folder.id(), operation.id(), operation.memberId(), operation.via()));
    }
  }

  private Outcome delete(Link link) {
    pictures.deleteOnceUnused(link.pictureId());
    link.markDeleted();
    links.saveAndFlush(link);
    return Outcome.APPLIED;
  }

  private static UUID folderId(Operation operation) {
    FieldErrors errors = new FieldErrors();
    UUID folderId = errors.requiredUuid("folderId", operation.text("folderId"));
    errors.throwIfAny();
    return Objects.requireNonNull(folderId);
  }

  /** Links changed since {@code version}; one the Member doesn't see now is a tombstone (A1). */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    List<Link> changed = links.findByVersionGreaterThan(version);
    Map<UUID, Folder> foldersById =
        folders.findAllById(changed.stream().map(Link::folderId).distinct().toList()).stream()
            .collect(Collectors.toMap(Folder::id, Function.identity()));
    return SyncRow.changes(
        changed,
        link -> foldersById.get(link.folderId()).visibleTo(memberId),
        (link, fields) -> {
          fields.put("folderId", link.folderId().toString());
          fields.put("address", link.address());
          fields.put("title", link.title());
          fields.put("note", link.note());
          fields.put("pageTitle", link.pageTitle());
          fields.put("pictureId", link.pictureId() == null ? null : link.pictureId().toString());
          fields.put("creatorId", link.creatorId().toString());
          fields.put("createdAt", link.createdAt().toString());
        });
  }
}
