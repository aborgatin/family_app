package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What other modules may ask about Folders and Links (spec #235): read-only, as of the caller's
 * transaction. Deleted ones are left out everywhere. The reads for a Member apply Visibility (A1):
 * another Member's Private Folder, and its Links, are treated as unknown.
 */
public interface Links {

  /** The Folder with who sees it, or empty when it is unknown or deleted. */
  Optional<FolderSummary> folder(UUID folderId);

  /**
   * {@code folder.not_found}, for a Folder that is unknown or that the Member doesn't see: what a
   * module answers when its own row names such a Folder.
   */
  static ApiException folderNotFound(UUID folderId) {
    return Folder.notFound(folderId);
  }

  /** Whether the Folder existed and was deleted (a deleted Folder stays deleted). */
  boolean folderDeleted(UUID folderId);

  /** Those of these Links that still exist, by id, wherever they are now, with who sees them. */
  Map<UUID, SavedLink> links(Collection<UUID> linkIds);

  /** The Folders this Member sees, in the order of «Ссылки»: their pinned ones, then by name. */
  List<SeenFolder> foldersSeenBy(UUID memberId);

  /**
   * The Folder to offer this Member first for a new Link: the one they last saved a Link into
   * themselves (not through an Assistant); if that is gone or no longer seen, the Folder they
   * started with, else the first of {@link #foldersSeenBy}; empty when they see none.
   */
  Optional<SeenFolder> folderToOfferFirst(UUID memberId);

  /**
   * The Folder with its Links, newest first, as this Member sees it; {@code folder.not_found} when
   * it is unknown, deleted, or another Member's Private one.
   */
  FolderContents contents(UUID folderId, UUID memberId);

  /** The Link, or empty when it is unknown, deleted, or in a Folder this Member doesn't see. */
  Optional<SavedLink> link(UUID linkId, UUID memberId);

  /**
   * The Links this Member sees whose title or description shown ({@link SavedLink#shownTitle},
   * {@link SavedLink#shownDescription}), note or address contains {@code text}, or whose Kept
   * page's author or one of its texts does, ignoring case and ё/е, newest first; none for a blank
   * text. The Kept page's text itself isn't given.
   */
  List<SavedLink> search(UUID memberId, String text);
}
