package io.github.aborgatin.familyapp.links.shortcut;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.links.Links;
import io.github.aborgatin.familyapp.links.SeenFolder;
import io.github.aborgatin.familyapp.sync.SyncLock;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.sync.Writes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What a Shortcut key does for its Member (spec #235, ticket #266): offers their Folders and saves
 * a Link into one, through the sync push like the app's own, so the same rules and events hold.
 */
@Service
class ShortcutLinks {

  private final Links links;
  private final Writes writes;
  private final SyncLock lock;

  ShortcutLinks(Links links, Writes writes, SyncLock lock) {
    this.links = links;
    this.writes = writes;
    this.lock = lock;
  }

  /** The labels of the Folders the Member sees, the last used first; never none. */
  @Transactional(readOnly = true)
  List<String> folders(UUID memberId) {
    List<String> offered = labels(memberId).all();
    if (offered.isEmpty()) {
      throw new ApiException(HttpStatus.CONFLICT, ShortcutMessages.NO_FOLDERS);
    }
    return offered;
  }

  /**
   * Saves the address in {@code shared} into the Folder {@link #folders} called {@code label}. No
   * {@code via}: it is the Member's own Link, and its Folder becomes the last used.
   */
  @Transactional
  void save(UUID memberId, @Nullable String shared, @Nullable String label, @Nullable String note) {
    String address = SharedAddress.in(shared);
    lock.lock(); // The Folder found is still there when the Link goes into it.
    SeenFolder folder =
        labels(memberId)
            .folder(label == null ? "" : label)
            .orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, ShortcutMessages.FOLDER_GONE));
    Map<String, Object> fields = new HashMap<>();
    fields.put("folderId", folder.id().toString());
    fields.put("address", address);
    fields.put("note", note);
    writes.push(memberId, null, List.of(Write.upsert("link", UUID.randomUUID(), fields)));
  }

  private FolderLabels labels(UUID memberId) {
    List<SeenFolder> folders = new ArrayList<>(links.foldersSeenBy(memberId));
    links
        .folderToOfferFirst(memberId)
        .ifPresent(
            first -> {
              folders.removeIf(folder -> folder.id().equals(first.id()));
              folders.add(0, first);
            });
    return new FolderLabels(folders);
  }
}
