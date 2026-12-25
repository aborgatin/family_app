package io.github.aborgatin.familyapp.links.page;

import io.github.aborgatin.familyapp.links.preview.PageFetch;
import java.net.URI;
import java.util.Optional;
import org.springframework.lang.Nullable;

/**
 * One thing a post shows, as its page names it.
 *
 * @param picture where the picture, or a video's cover, is; empty when the page doesn't say
 */
public record PageMedia(KeptMedia.Kind kind, Optional<URI> picture) {

  /** {@code address}: as the page writes it. */
  static PageMedia of(KeptMedia.Kind kind, @Nullable String address) {
    return new PageMedia(kind, PageFetch.address(address));
  }
}
