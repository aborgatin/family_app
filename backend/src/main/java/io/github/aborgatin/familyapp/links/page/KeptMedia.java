package io.github.aborgatin.familyapp.links.page;

import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * One thing a part of a Kept page shows, as it is stored and synced (ticket #310).
 *
 * @param pictureId the picture's, or for a video its cover's; {@code null}, as the size is, for a
 *     video whose cover couldn't be got: it still has its place
 * @param width in pixels, as {@code height}: of the stored picture, so its room is known before it
 *     is loaded
 */
public record KeptMedia(
    Kind kind, @Nullable UUID pictureId, @Nullable Integer width, @Nullable Integer height) {

  /** What it is; the web app shows none it doesn't know. */
  public enum Kind {
    PICTURE,
    VIDEO
  }
}
