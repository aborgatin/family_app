package io.github.aborgatin.familyapp.links.page;

import io.github.aborgatin.familyapp.links.preview.PageFetch;
import java.net.URI;
import java.util.Optional;
import org.springframework.lang.Nullable;

/**
 * One thing a post shows, as its page names it.
 *
 * @param picture where the picture, or a video's cover, is; empty when the page doesn't say
 * @param video a video's file, when the app gets it itself ({@link SourceReader#givesVideos})
 */
public record PageMedia(KeptMedia.Kind kind, Optional<URI> picture, Optional<PageVideo> video) {

  /** {@code address}: as the page writes it. */
  static PageMedia of(KeptMedia.Kind kind, @Nullable String address) {
    return new PageMedia(kind, PageFetch.address(address), Optional.empty());
  }

  static PageMedia picture(URI address) {
    return new PageMedia(KeptMedia.Kind.PICTURE, Optional.of(address), Optional.empty());
  }

  /** A video of a source that gives its file; {@code cover} and {@code file} as the page writes. */
  static PageMedia video(@Nullable String cover, String id, @Nullable String file) {
    return new PageMedia(
        KeptMedia.Kind.VIDEO,
        PageFetch.address(cover),
        PageFetch.address(file).map(address -> new PageVideo(id, address)));
  }
}
