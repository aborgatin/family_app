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

  /** The picture at the address, made ready to be kept; empty when it can't be had. */
  public Optional<Picture> get(URI address) {
    return get(address, fetch::get);
  }

  /** {@link #get(URI)}, by what was brought from home. */
  public Optional<Picture> get(URI address, BroughtAnswers brought) {
    return get(address, brought::get);
  }

  private Optional<Picture> get(URI address, SafeFetch.Way way) {
    try {
      SafeFetch.Fetched file =
          way.get(address, "image/jpeg,image/png", PagePreviews.MAX_PICTURE_BYTES, SafeFetch.APP);
      return file.whole() ? Optional.of(pictures.picture(file.body())) : Optional.empty();
    } catch (IOException | UnusablePictureException e) {
      log.debug("No picture for a Kept page", e);
      return Optional.empty();
    }
  }
}
