package io.github.aborgatin.familyapp.recipes;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.picture.SmallPictures;
import io.github.aborgatin.familyapp.picture.UnusablePictureException;
import java.util.List;
import org.springframework.http.HttpStatus;

/**
 * A cover as it is stored, made from the picture a Member uploads (ADR-0016): a JPEG of at most 400
 * KB, 1280 pixels long, sharp across a phone's screen.
 */
final class CoverImage {

  /** Above any phone's photo (48 to 50 million). */
  private static final long MAX_PIXELS = 60_000_000;

  /** The most a JPEG can have, so no camera's panorama is over it: only a PNG can be. */
  private static final int MAX_SIDE = 65_535;

  /**
   * A progressive photo has about ten. Each takes up to ~0.2 s at 60 megapixels, so ~5 s in all.
   */
  private static final int MAX_SCANS = 30;

  /**
   * One cover is read at a time over the whole server. Memory it takes meanwhile, measured: ~50 MB
   * for a photo of 60 megapixels (~250 MB for a progressive one, ~430 MB with its colours at full
   * size, outside the heap), and ~450 MB for a PNG of 16 bits a colour just too small to be read by
   * every nth pixel. Only a progressive JPEG of four channels, which no camera makes, takes more:
   * ~600 MB. A PNG as wide as {@link #MAX_SIDE} takes under 50 MB.
   */
  private static final SmallPictures covers =
      new SmallPictures(
          List.of(1280, 960, 640),
          400 * 1024,
          new SmallPictures.Limits(MAX_PIXELS, MAX_SIDE, MAX_SCANS));

  private CoverImage() {}

  /**
   * The cover made from the file. {@code recipe.cover_unsupported_type} (415) when it isn't a JPEG
   * or a PNG, or is a broken one; {@code recipe.cover_too_large} (413) for too many pixels, in all
   * or in a row, or too many scans.
   */
  static byte[] of(byte[] file) {
    try {
      return covers.of(file);
    } catch (UnusablePictureException e) {
      throw switch (e.reason()) {
        case TOO_LARGE -> tooLarge();
        case UNSUPPORTED ->
            new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "recipe.cover_unsupported_type");
      };
    }
  }

  static ApiException tooLarge() {
    return new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "recipe.cover_too_large");
  }
}
