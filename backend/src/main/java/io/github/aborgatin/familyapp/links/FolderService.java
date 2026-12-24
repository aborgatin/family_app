package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.icon.IconSet;
import io.github.aborgatin.familyapp.lists.Visibility;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** The {@code folder} table of the sync push and pull (spec #235, ticket #262). */
@Service
class FolderService implements SyncableTable {

  private static final int MAX_NAME = 100;

  private final FolderRepository folders;
  private final LinkRepository links;
  private final FolderPinRepository pins;
  private final LinkPictures pictures;
  private final UnusedVideos unusedVideos;
  private final VideoDownloads downloads;
  private final KeptPages keptPages;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  FolderService(
      FolderRepository folders,
      LinkRepository links,
      FolderPinRepository pins,
      LinkPictures pictures,
      UnusedVideos unusedVideos,
      VideoDownloads downloads,
      KeptPages keptPages,
      ApplicationEventPublisher events,
      Clock clock) {
    this.folders = folders;
    this.links = links;
    this.pins = pins;
    this.pictures = pictures;
    this.unusedVideos = unusedVideos;
    this.downloads = downloads;
    this.keptPages = keptPages;
    this.events = events;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "folder";
  }

  /**
   * An upsert creates the Folder ({@code name} and {@code visibility} required; the pushing Member
   * becomes the Owner) or changes the fields it carries: also {@code icon} and {@code iconColor},
   * codes of {@link IconSet} or {@code null} for the default. Any Member who sees the Folder may
   * rename it and change its icon; only the Owner changes the Visibility or deletes it ({@code
   * folder.owner_only}). A delete takes its Links, their Kept pages and its Pins with it. Delete
   * wins; another Member's Private Folder is {@code folder.not_found} (A1).
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<Folder> existing = folders.findById(operation.id());
    if (existing.isPresent()
        && !existing.get().deleted()
        && !existing.get().visibleTo(operation.memberId())) {
      throw Folder.notFound(operation.id());
    }
    return Outcome.deleteWins(
        operation, existing, this::upsert, folder -> delete(folder, operation.memberId()));
  }

  private Outcome upsert(Operation operation, Optional<Folder> existing) {
    FieldErrors errors = new FieldErrors();
    String name =
        existing.isPresent() && !operation.has("name")
            ? existing.get().name()
            : errors.requiredText("name", operation.text("name"), MAX_NAME);
    Visibility visibility =
        existing.isPresent() && !operation.has("visibility")
            ? existing.get().visibility()
            : errors.requiredChoice(
                "visibility", operation.text("visibility"), Visibility.values());
    errors.throwIfAny();
    String icon = IconSet.picture("icon", operation.text("icon"), "folder.icon_invalid");
    String iconColor =
        IconSet.color("iconColor", operation.text("iconColor"), "folder.icon_color_invalid");
    boolean visibilityChanges = existing.isPresent() && existing.get().visibility() != visibility;
    if (visibilityChanges) {
      requireOwner(existing.get(), operation.memberId());
    }

    Folder folder =
        existing.orElseGet(
            () ->
                Folder.of(operation.id(), operation.memberId(), name, visibility, clock.instant()));
    folder.rename(name);
    folder.visibility(visibility);
    if (operation.has("icon")) {
      folder.icon(icon);
    }
    if (operation.has("iconColor")) {
      folder.iconColor(iconColor);
    }
    folders.saveAndFlush(folder);
    if (visibilityChanges) {
      if (folder.isPrivate()) {
        events.publishEvent(new FolderUnshared(folder.id()));
      }
      links.bumpVersionsInFolder(folder.id());
      keptPages.visibilityChanged(folder.id());
    }
    return Outcome.APPLIED;
  }

  private Outcome delete(Folder folder, UUID memberId) {
    requireOwner(folder, memberId);
    folder.markDeleted();
    folders.saveAndFlush(folder);
    links.pictureIdsInFolder(folder.id()).forEach(pictures::deleteOnceUnused);
    links.videoIdsInFolder(folder.id()).forEach(unusedVideos::add);
    downloads.forgetFolder(folder.id());
    keptPages.deleteInFolder(folder.id());
    links.markDeletedInFolder(folder.id());
    pins.markDeletedOfFolder(folder.id());
    if (!folder.isPrivate()) {
      events.publishEvent(new FolderUnshared(folder.id()));
    }
    return Outcome.APPLIED;
  }

  private static void requireOwner(Folder folder, UUID memberId) {
    if (!folder.ownerId().equals(memberId)) {
      throw new ApiException(HttpStatus.FORBIDDEN, "folder.owner_only");
    }
  }

  /**
   * Folders changed since {@code version}; another Member's Private one is a tombstone (A1), so a
   * Folder made Private disappears from their device.
   */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        folders.findByVersionGreaterThan(version),
        folder -> folder.visibleTo(memberId),
        (folder, fields) -> {
          fields.put("name", folder.name());
          fields.put("visibility", folder.visibility().name());
          fields.put("ownerId", folder.ownerId().toString());
          fields.put("starting", folder.starting());
          fields.put("icon", folder.icon());
          fields.put("iconColor", folder.iconColor());
          fields.put("createdAt", folder.createdAt().toString());
        });
  }
}
