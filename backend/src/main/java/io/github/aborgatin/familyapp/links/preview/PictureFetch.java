package io.github.aborgatin.familyapp.links.preview;

import io.github.aborgatin.familyapp.picture.SmallPictures;
import io.github.aborgatin.familyapp.picture.SmallPictures.Picture;
import io.github.aborgatin.familyapp.picture.UnusablePictureException;
import java.io.IOException;
import java.net.URI;
import java.util.List;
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

  /** The longest side kept, in pixels: sharp enough to read a slide's text full screen. */
  public static final int LONGEST_SIDE = 1600;

  /** The bytes are far above a usual one's. */
  private final SmallPictures pictures =
      new SmallPictures(
          List.of(LONGEST_SIDE, 1280, 960), 1024 * 1024, PagePreviews.PICTURE_LIMITS);

  private final SafeFetch fetch;

  PictureFetch(SafeFetch fetch) {
    this.fetch = fetch;
  }

  /** What came of asking for a picture. */
  public sealed interface Got {

    /** The picture, made ready to be kept. */
    record Found(Picture picture) implements Got {}

    /** It is gone, or is no picture that may be kept: there is none, wherever it is asked from. */
    record None() implements Got {}

    /** The site refused it: asked from elsewhere it might give it. */
    record Refused() implements Got {}

    /** There was no answer, or the site failed: another time or from elsewhere there might be. */
    record NotNow() implements Got {}

    /** Whether asking from elsewhere might give the picture there isn't. */
    default boolean withheld() {
      return this instanceof Refused || this instanceof NotNow;
    }
  }

  /** The picture at the address. */
  public Got get(URI address) {
    return get(address, fetch::get);
  }

  /** {@link #get(URI)}, by what was brought from home. */
  public Got get(URI address, BroughtAnswers brought) {
    return get(address, brought::get);
  }

  private Got get(URI address, SafeFetch.Fetcher fetcher) {
    try {
      SafeFetch.Fetched file =
          fetcher.get(
              address, "image/jpeg,image/png", PagePreviews.MAX_PICTURE_BYTES, SafeFetch.APP);
      return file.whole() ? new Got.Found(pictures.picture(file.body())) : new Got.None();
    } catch (SafeFetch.GoneException | UnusablePictureException e) {
      log.debug("No picture for a Kept page", e);
      return new Got.None();
    } catch (SafeFetch.RefusedException e) {
      log.debug("No picture for a Kept page from here", e);
      return new Got.Refused();
    } catch (IOException e) {
      log.debug("No picture for a Kept page now", e);
      return new Got.NotNow();
    }
  }
}
