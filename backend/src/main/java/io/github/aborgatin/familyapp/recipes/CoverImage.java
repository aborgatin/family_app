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

  /**
   * One cover is read at a time over the whole server. Memory it takes meanwhile, measured: ~50 MB
   * for a photo of 60 megapixels (~250 MB for a progressive one, outside the heap), at worst ~450
   * MB, for a PNG of 16 bits a colour just too small to be read by every nth pixel.
   */
  private static final SmallPictures covers =
      new SmallPictures(
          List.of(1280, 960, 640), 400 * 1024, SmallPictures.Limits.ofPixels(MAX_PIXELS));

  private CoverImage() {}

  /**
   * The cover made from the file. {@code recipe.cover_unsupported_type} (415) when it isn't a JPEG
   * or a PNG, or is a broken one; {@code recipe.cover_too_large} (413) for too many pixels.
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
