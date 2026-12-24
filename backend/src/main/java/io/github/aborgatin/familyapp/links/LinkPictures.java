package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.files.EncryptedFiles;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The pictures of Links' pages (ticket #263), small JPEGs kept encrypted under {@code
 * link-pictures/}. As a Recipe's cover (ADR-0016), an object never changes: the Link names its
 * picture's id, and an object no Link names is deleted.
 */
@Component
class LinkPictures {

  private final LinkRepository links;
  private final FolderRepository folders;
  private final EncryptedFiles files;

  /** Deletes one object after another: a Folder's hundreds never hold up the push. */
  private final ExecutorService deleter =
      Executors.newSingleThreadExecutor(
          runnable -> {
            Thread thread = new Thread(runnable, "link-pictures-deleter");
            thread.setDaemon(true);
            return thread;
          });

  LinkPictures(LinkRepository links, FolderRepository folders, EncryptedFiles files) {
    this.links = links;
    this.folders = folders;
    this.files = files;
  }

  /** Stores the picture; its id, for a Link to name. */
  UUID store(byte[] picture) {
    UUID pictureId = UUID.randomUUID();
    files.put(objectKey(pictureId), picture);
    return pictureId;
  }

  /**
   * The picture, a JPEG, of a Link the Member sees; {@code link.picture_not_found} (404) else, or
   * when the store has lost it.
   */
  byte[] read(UUID pictureId, UUID memberId) {
    return links
        .findByPictureIdAndDeletedFalse(pictureId)
        .flatMap(link -> folders.findById(link.folderId()))
        .filter(folder -> folder.visibleTo(memberId))
        .flatMap(folder -> files.get(objectKey(pictureId)))
        .orElseThrow(
            () ->
                new ApiException(
                    HttpStatus.NOT_FOUND,
                    "link.picture_not_found",
                    Map.of("pictureId", pictureId.toString())));
  }

  /**
   * Deletes the picture ({@code null}: none), which the current transaction takes from its Link,
   * soon after that is committed.
   */
  void deleteOnceUnused(@Nullable UUID pictureId) {
    if (pictureId == null) {
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            deleter.execute(() -> deleteUnused(pictureId));
          }
        });
  }

  /** Deletes the picture ({@code null}: none) unless a Link names it. */
  void deleteUnused(@Nullable UUID pictureId) {
    // Asked after the commit: a rejected operation's savepoint may have undone the delete.
    if (pictureId != null && !links.existsByPictureIdAndDeletedFalse(pictureId)) {
      files.delete(objectKey(pictureId));
    }
  }

  private static String objectKey(UUID pictureId) {
    return "link-pictures/" + pictureId;
  }
}
