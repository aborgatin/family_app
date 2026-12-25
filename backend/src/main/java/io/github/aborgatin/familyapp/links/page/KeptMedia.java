package io.github.aborgatin.familyapp.links.page;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * One thing a part of a Kept page shows, as it is stored and synced (ticket #310).
 *
 * @param pictureId the picture's, or for a video its cover's; {@code null}, as the size is, for a
 *     video whose cover couldn't be got: it still has its place
 * @param width in pixels, as {@code height}: of the stored picture, so its room is known before it
 *     is loaded
 * @param linkVideo it is the one video of the page that the Link has, when it has any (ticket
 *     #314); left out of the JSON when it isn't
 */
public record KeptMedia(
    Kind kind,
    @Nullable UUID pictureId,
    @Nullable Integer width,
    @Nullable Integer height,
    @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean linkVideo) {

  /** What it is; the web app shows none it doesn't know. */
  public enum Kind {
    PICTURE,
    VIDEO
  }

  /** The same, as the place of the Link's video. */
  public KeptMedia asLinkVideo() {
    return new KeptMedia(kind, pictureId, width, height, true);
  }
}
