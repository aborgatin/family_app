package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.lists.Visibility;
import java.util.List;
import java.util.UUID;

/**
 * A Folder as other modules see it ({@link Links#folder}), with the Members who see it: the Owner
 * of a Private one, every Member for a Shared one.
 */
public record FolderSummary(
    UUID id, String name, Visibility visibility, UUID ownerId, List<UUID> seenBy) {

  /** Whether the Folder is Private: seen by its Owner alone. */
  public boolean isPrivate() {
    return visibility == Visibility.PRIVATE;
  }
}
