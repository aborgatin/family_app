package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.files.EncryptedFiles;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** The pictures of a Link, its page's own or its post's, for the Members who see the Link (A1). */
@Component
class SeenPictures {

  private final FolderRepository folders;
  private final EncryptedFiles files;

  SeenPictures(FolderRepository folders, EncryptedFiles files) {
    this.folders = folders;
    this.files = files;
  }

  /**
   * The picture under the object key; {@code link.picture_not_found} (404) when no Link names it
   * ({@code link} is empty), the Member doesn't see that Link, or the store has lost it.
   */
  byte[] read(Optional<Link> link, UUID pictureId, String objectKey, UUID memberId) {
    return link.flatMap(one -> folders.findById(one.folderId()))
        .filter(folder -> folder.visibleTo(memberId))
        .flatMap(folder -> files.get(objectKey))
        .orElseThrow(
            () ->
                new ApiException(
                    HttpStatus.NOT_FOUND,
                    "link.picture_not_found",
                    Map.of("pictureId", pictureId.toString())));
  }
}
