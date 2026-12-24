package io.github.aborgatin.familyapp.links.shortcut;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.links.KeptVideos;
import io.github.aborgatin.familyapp.links.Links;
import io.github.aborgatin.familyapp.links.NewVideoLink;
import io.github.aborgatin.familyapp.links.SeenFolder;
import io.github.aborgatin.familyapp.links.video.VideoForm;
import io.github.aborgatin.familyapp.sync.SyncLock;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.sync.Writes;
import java.io.IOException;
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
 * a Link into one, through the sync push like the app's own, so the same rules and events hold; a
 * video from the phone through {@link KeptVideos}, as the app's own upload.
 */
@Service
class ShortcutLinks {

  private final Links links;
  private final Writes writes;
  private final SyncLock lock;
  private final KeptVideos videos;

  ShortcutLinks(Links links, Writes writes, SyncLock lock, KeptVideos videos) {
    this.links = links;
    this.writes = writes;
    this.lock = lock;
    this.videos = videos;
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
    SeenFolder folder = folder(memberId, label);
    Map<String, Object> fields = new HashMap<>();
    fields.put("folderId", folder.id().toString());
    fields.put("address", address);
    fields.put("note", note);
    writes.push(memberId, null, List.of(Write.upsert("link", UUID.randomUUID(), fields)));
  }

  /** The largest video {@link #saveVideo} takes, in bytes. */
  long maxVideoBytes() {
    return videos.maxBytes();
  }

  /**
   * Saves the form's {@code file}, a video, as a Link without an address into the {@code folder},
   * with the {@code note} if there is one. The Folder is looked up once the video is here, whatever
   * order the phone sends the fields in, and before it too when it is named first, so a long upload
   * isn't for nothing. No transaction is open meanwhile.
   */
  void saveVideo(UUID memberId, VideoForm form) throws IOException {
    UUID linkId = UUID.randomUUID();
    if (form.field("folder") != null) {
      videos.canSaveAsLink(memberId, videoLink(memberId, linkId, form));
    }
    videos.saveAsLink(memberId, form.file(), () -> videoLink(memberId, linkId, form));
  }

  private NewVideoLink videoLink(UUID memberId, UUID linkId, VideoForm form) {
    SeenFolder folder = folder(memberId, form.field("folder"));
    return new NewVideoLink(linkId, folder.id(), null, form.field("note"));
  }

  private SeenFolder folder(UUID memberId, @Nullable String label) {
    return labels(memberId)
        .folder(label == null ? "" : label)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ShortcutMessages.FOLDER_GONE));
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
