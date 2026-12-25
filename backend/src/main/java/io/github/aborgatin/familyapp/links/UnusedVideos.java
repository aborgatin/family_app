package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.files.LargeEncryptedFiles;
import java.time.Clock;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** The videos in the bucket that no Link names ({@code unused_video}, ticket #267). */
@Component
class UnusedVideos extends UnusedFiles {

  private final LinkRepository links;
  private final LargeEncryptedFiles files;

  UnusedVideos(
      LinkRepository links,
      LargeEncryptedFiles files,
      JdbcTemplate jdbc,
      ApplicationEventPublisher events,
      Clock clock) {
    super("unused_video", "video_id", jdbc, events, clock);
    this.links = links;
    this.files = files;
  }

  @Override
  boolean isNamed(UUID videoId) {
    return links.findByVideoId(videoId).isPresent();
  }

  @Override
  void delete(UUID videoId) {
    files.delete(KeptVideo.objectKey(videoId));
  }
}
