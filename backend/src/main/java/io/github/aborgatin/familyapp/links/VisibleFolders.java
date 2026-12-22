package io.github.aborgatin.familyapp.links;

import java.util.UUID;
import org.springframework.stereotype.Component;

/** Privacy (A1) for what belongs to a Folder: another Member's Private Folder is unknown. */
@Component
class VisibleFolders {

  private final FolderRepository folders;

  VisibleFolders(FolderRepository folders) {
    this.folders = folders;
  }

  /** The Folder, deleted or not, when this Member may see it; else {@code folder.not_found}. */
  Folder find(UUID folderId, UUID memberId) {
    return folders
        .findById(folderId)
        .filter(folder -> folder.visibleTo(memberId))
        .orElseThrow(() -> Folder.notFound(folderId));
  }
}
