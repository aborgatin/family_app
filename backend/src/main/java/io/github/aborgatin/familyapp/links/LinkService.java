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
import org.springframework.lang.Nullable;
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
  private final UnusedVideos unusedVideos;
  private final VideoDownloads downloads;
  private final KeptPages keptPages;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  LinkService(
      LinkRepository links,
      FolderRepository folders,
      VisibleFolders visibleFolders,
      LastFolderService lastFolders,
      PendingPreviews previews,
      LinkPictures pictures,
      UnusedVideos unusedVideos,
      VideoDownloads downloads,
      KeptPages keptPages,
      ApplicationEventPublisher events,
      Clock clock) {
    this.links = links;
    this.folders = folders;
    this.visibleFolders = visibleFolders;
    this.lastFolders = lastFolders;
    this.previews = previews;
    this.pictures = pictures;
    this.unusedVideos = unusedVideos;
    this.downloads = downloads;
    this.keptPages = keptPages;
    this.events = events;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "link";
  }

  /**
   * An upsert saves the Link ({@code folderId} and {@code address} required; the pushing Member
   * becomes the Creator) or changes the fields it carries, never the address ({@code
   * link.address_immutable}); {@code folderId} moves it. A delete soft-deletes. {@code videoId:
   * null} removes the Kept video, not from a Link without an address, which would have nothing left
   * ({@code link.video_only}); a video comes only by its upload ({@link KeptVideos}). A new Link
   * has its page read later, for its preview ({@link LinkPreviews}) and, of a known source, to be
   * kept ({@link KeptPageReading}), and is a job for the downloader ({@link VideoDownloads}).
   * Delete wins, also over saving into a deleted Folder. A Link in another Member's Private Folder,
   * and such a Folder, are {@code folder.not_found} (A1).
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
    Link link =
        new Link(operation.id(), folder.id(), operation.memberId(), clock.instant(), details);
    keptPages.expect(link);
    save(link, operation.via());
    downloads.add(link);
    keptPages.queue(link);
    previews.add(operation.id(), Objects.requireNonNull(details.address()));
    if (!operation.quiet()) {
      added(folder.id(), operation.id(), operation.memberId(), operation.via());
    }
    return Outcome.APPLIED;
  }

  private void save(Link link, @Nullable String via) {
    links.saveAndFlush(link);
    if (via == null) {
      lastFolders.savedInto(link.folderId(), link.creatorId());
    }
  }

  /**
   * Whether the uploaded video may become this Link as things are now: what {@link #saveVideo} will
   * refuse is thrown here already. {@code false} when an earlier try has saved it.
   */
  boolean canSaveVideo(NewVideoLink link, UUID memberId) {
    if (isSaved(link, memberId)) {
      return false;
    }
    folderFor(link, memberId);
    return true;
  }

  /**
   * Saves the video as a Link without an address, the Member's own as any they save: its Folder
   * becomes the last used and {@link LinkAdded} tells of it. {@code folder.not_found} when the
   * Folder is gone or unseen by now, {@code link.not_found} when the Link itself was deleted. The
   * same upload again changes nothing: {@code false}, and the video is not used.
   */
  boolean saveVideo(NewVideoLink link, UUID memberId, KeptVideo video) {
    if (isSaved(link, memberId)) {
      return false;
    }
    Folder folder = folderFor(link, memberId);
    Link saved =
        new Link(
            link.linkId(),
            folder.id(),
            memberId,
            clock.instant(),
            LinkDetails.ofVideo(link.title(), link.note()));
    saved.changeVideo(video);
    save(saved, null);
    added(folder.id(), link.linkId(), memberId, null);
    return true;
  }

  /** {@code link.not_found} for a Link of this id that is deleted, unseen, or another one. */
  private boolean isSaved(NewVideoLink link, UUID memberId) {
    if (links.findById(link.linkId()).isEmpty()) {
      return false;
    }
    if (visible(link.linkId(), memberId).video() == null) {
      throw notFound(link.linkId());
    }
    return true;
  }

  private Folder folderFor(NewVideoLink link, UUID memberId) {
    LinkDetails.ofVideo(link.title(), link.note());
    Folder folder = visibleFolders.find(link.folderId(), memberId);
    if (folder.deleted()) {
      throw Folder.notFound(folder.id());
    }
    return folder;
  }

  /**
   * The Link, for a video to be put on: {@code link.not_found} when it is gone, or its Folder is
   * another Member's Private one by now, {@code link.video_exists} when it has a video.
   */
  Link withoutVideo(UUID linkId, UUID memberId) {
    Link link = visible(linkId, memberId);
    if (link.video() != null) {
      throw new ApiException(
          HttpStatus.CONFLICT, "link.video_exists", Map.of("linkId", linkId.toString()));
    }
    return link;
  }

  /** Puts the uploaded video on the Link ({@link #withoutVideo}); an edit, so no event. */
  void addVideo(UUID linkId, UUID memberId, KeptVideo video) {
    Link link = withoutVideo(linkId, memberId);
    link.changeVideo(video);
    links.saveAndFlush(link);
    downloads.forget(linkId);
  }

  /** The Member asks for the Link's video ({@link #withoutVideo}) to be got from its source. */
  void askForVideo(UUID linkId, UUID memberId) {
    downloads.ask(withoutVideo(linkId, memberId));
  }

  /** The Member asks for the Link's page to be kept ({@link KeptPages#ask}). */
  void askForPage(UUID linkId, UUID memberId) {
    keptPages.ask(visible(linkId, memberId));
  }

  private Link visible(UUID linkId, UUID memberId) {
    return links
        .findById(linkId)
        .filter(link -> !link.deleted())
        .filter(link -> folders.findById(link.folderId()).orElseThrow().visibleTo(memberId))
        .orElseThrow(() -> notFound(linkId));
  }

  private static ApiException notFound(UUID linkId) {
    return new ApiException(
        HttpStatus.NOT_FOUND, "link.not_found", Map.of("linkId", linkId.toString()));
  }

  private Outcome change(Operation operation, Link link, Folder from) {
    Folder to = operation.has("folderId") ? target(operation, link, from) : from;
    link.replace(LinkDetails.after(operation, link));
    link.moveTo(to.id());
    if (operation.has("videoId")) {
      removeVideo(operation, link);
    }
    links.saveAndFlush(link);
    if (from.isPrivate() != to.isPrivate()) {
      keptPages.moved(link.id());
    }
    if (from.isPrivate() && !to.id().equals(from.id()) && !operation.quiet()) {
      added(to.id(), link.id(), operation.memberId(), operation.via());
    }
    return Outcome.APPLIED;
  }

  private void removeVideo(Operation operation, Link link) {
    if (operation.text("videoId") != null) {
      new FieldErrors().add("videoId", FieldErrors.VALUE_INVALID).throwIfAny();
    }
    KeptVideo video = link.video();
    if (video == null) {
      return;
    }
    if (link.address() == null) {
      throw new ApiException(
          HttpStatus.CONFLICT, "link.video_only", Map.of("linkId", link.id().toString()));
    }
    unusedVideos.add(video.id());
    link.changeVideo(null);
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

  private void added(UUID folderId, UUID linkId, UUID memberId, @Nullable String via) {
    events.publishEvent(new LinkAdded(folderId, linkId, memberId, via));
  }

  private Outcome delete(Link link) {
    pictures.deleteOnceUnused(link.pictureId());
    if (link.video() != null) {
      unusedVideos.add(link.video().id());
    }
    downloads.forget(link.id());
    keptPages.deleteOf(link);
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
          fields.put("description", link.description());
          fields.put("pageTitle", link.pageTitle());
          fields.put("pageDescription", link.pageDescription());
          fields.put("pictureId", link.pictureId() == null ? null : link.pictureId().toString());
          KeptVideo video = link.video();
          fields.put("videoId", video == null ? null : video.id().toString());
          fields.put("videoSize", video == null ? null : video.size());
          VideoState state = link.videoState();
          fields.put("videoState", state == null ? null : state.name());
          PageState pageState = link.pageState();
          fields.put("pageState", pageState == null ? null : pageState.name());
          KeptSummary kept = link.kept();
          fields.put("keptPosts", kept == null ? null : kept.posts());
          fields.put("keptPictures", kept == null ? null : kept.pictures());
          fields.put("keptIncomplete", kept == null ? null : kept.incomplete());
          fields.put("creatorId", link.creatorId().toString());
          fields.put("createdAt", link.createdAt().toString());
        });
  }
}
