package io.github.aborgatin.familyapp.links.preview;

import io.github.aborgatin.familyapp.picture.SmallPictures;
import io.github.aborgatin.familyapp.picture.SmallPictures.Picture;
import io.github.aborgatin.familyapp.picture.UnusablePictureException;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Gets the pictures of Kept pages (ticket #310), by {@link SafeFetch} and with the limits of a
 * preview's picture on what a stranger's file may be; asked by the app's own name, as {@link
 * PageFetch}. Made by a maker of its own, so they hold up neither previews nor covers.
 */
@Component
public class PictureFetch {

  private static final Logger log = LoggerFactory.getLogger(PictureFetch.class);

  /** Sharp enough to read a slide's text full screen; the bytes are far above a usual one's. */
  private final SmallPictures pictures =
      new SmallPictures(List.of(1600, 1280, 960), 1024 * 1024, PagePreviews.PICTURE_LIMITS);

  private final SafeFetch fetch;

  PictureFetch(SafeFetch fetch) {
    this.fetch = fetch;
  }

  /**
   * What came of asking for a picture: made ready to be kept, or none.
   *
   * @param withheld there is none because the site refused it or gave no answer, so asked from
   *     elsewhere it might give one; not when it is gone, or is no picture that may be kept
   */
  public record Got(Optional<Picture> picture, boolean withheld) {

    /** There is no picture to be had, wherever it is asked from. */
    public static final Got NONE = new Got(Optional.empty(), false);

    private static final Got WITHHELD = new Got(Optional.empty(), true);
  }

  /** The picture at the address. */
  public Got get(URI address) {
    return get(address, fetch::get);
  }

  /** {@link #get(URI)}, by what was brought from home. */
  public Got get(URI address, BroughtAnswers brought) {
    return get(address, brought::get);
  }

  private Got get(URI address, SafeFetch.Way way) {
    try {
      SafeFetch.Fetched file =
          way.get(address, "image/jpeg,image/png", PagePreviews.MAX_PICTURE_BYTES, SafeFetch.APP);
      return file.whole() ? new Got(Optional.of(pictures.picture(file.body())), false) : Got.NONE;
    } catch (SafeFetch.GoneException | UnusablePictureException e) {
      log.debug("No picture for a Kept page", e);
      return Got.NONE;
    } catch (IOException e) {
      log.debug("No picture for a Kept page now, or for this server", e);
      return Got.WITHHELD;
    }
  }
}
