package io.github.aborgatin.familyapp.links.preview;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import org.springframework.stereotype.Component;

/**
 * Gets the file of a video that a source's page names (ticket #314), by {@link SafeFetch} as the
 * page itself, but read as it arrives: it may be far larger than the memory. Its size, its form and
 * its whole time are for whoever reads it to check.
 */
@Component
public class VideoFetch {

  private final SafeFetch fetch;

  VideoFetch(SafeFetch fetch) {
    this.fetch = fetch;
  }

  /** What is done with the file while it arrives. */
  @FunctionalInterface
  public interface Use {

    /** {@code size}: in bytes, as the site says it; below 0 when it doesn't. */
    void of(InputStream file, long size) throws IOException;
  }

  /** An {@link IOException} when the site doesn't give the file, or it breaks off. */
  public void get(URI address, Use use) throws IOException {
    fetch.stream(address, "video/mp4,video/*;q=0.8", PageFetch.AGENT, use);
  }
}
