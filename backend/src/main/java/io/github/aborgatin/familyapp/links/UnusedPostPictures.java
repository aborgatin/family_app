package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.files.EncryptedFiles;
import java.time.Clock;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The pictures in the bucket that no Kept page names ({@code unused_post_picture}, ticket #310).
 */
@Component
class UnusedPostPictures extends UnusedFiles {

  private final KeptPageRepository pages;
  private final EncryptedFiles files;

  UnusedPostPictures(
      KeptPageRepository pages,
      EncryptedFiles files,
      JdbcTemplate jdbc,
      ApplicationEventPublisher events,
      Clock clock) {
    super("unused_post_picture", "picture_id", jdbc, events, clock);
    this.pages = pages;
    this.files = files;
  }

  static String objectKey(UUID pictureId) {
    return "post-pictures/" + pictureId;
  }

  @Override
  boolean isNamed(UUID pictureId) {
    return pages.findByPicture(pictureId).isPresent();
  }

  @Override
  void delete(UUID pictureId) {
    files.deleteOrFail(objectKey(pictureId));
  }
}
