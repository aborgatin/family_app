package io.github.aborgatin.familyapp.notifications.mute;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Who Muted a List or a Folder, for sending a Batch (spec #104 "Sending a Batch", ticket #111; spec
 * #235, ticket #264).
 */
@Component
public class Mutes {

  private final MuteRepository mutes;
  private final FolderMuteRepository folderMutes;

  Mutes(MuteRepository mutes, FolderMuteRepository folderMutes) {
    this.mutes = mutes;
    this.folderMutes = folderMutes;
  }

  /** The Members with a live Mute of the List, as of the caller's transaction. */
  public Set<UUID> mutedBy(UUID listId) {
    return mutes.findByListIdAndDeletedFalse(listId).stream()
        .map(Mute::memberId)
        .collect(Collectors.toSet());
  }

  /** The Members with a live Mute of the Folder, as of the caller's transaction. */
  public Set<UUID> folderMutedBy(UUID folderId) {
    return folderMutes.findByFolderIdAndDeletedFalse(folderId).stream()
        .map(FolderMute::memberId)
        .collect(Collectors.toSet());
  }
}
