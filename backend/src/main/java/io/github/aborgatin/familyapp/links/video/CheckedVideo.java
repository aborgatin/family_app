package io.github.aborgatin.familyapp.links.video;

import io.github.aborgatin.familyapp.error.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * A video file as it arrives, checked on the way: reading it throws {@code link.video_too_large}
 * past its largest size, {@code link.video_unsupported} as soon as it can't be a video taken (MP4
 * or MOV, H.264 or HEVC), at its end at the latest, and an {@link IOException} once it takes too
 * long. So whoever read it to the end has a whole, good video.
 */
public final class CheckedVideo extends InputStream {

  private final InputStream file;
  private final long maxBytes;
  private final Clock clock;
  private final Instant deadline;
  private final VideoTracks tracks = new VideoTracks();
  private long size;
  private boolean whole;

  public CheckedVideo(InputStream file, long maxBytes, Clock clock, Instant deadline) {
    this.file = file;
    this.maxBytes = maxBytes;
    this.clock = clock;
    this.deadline = deadline;
  }

  /** {@code link.video_too_large}, saying how large one may be. */
  public static ApiException tooLarge(long maxBytes) {
    return new ApiException(
        HttpStatus.PAYLOAD_TOO_LARGE, "link.video_too_large", Map.of("maxBytes", maxBytes));
  }

  @Override
  public int read() throws IOException {
    byte[] one = new byte[1];
    return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
  }

  @Override
  public int read(byte[] into, int offset, int length) throws IOException {
    int read = file.read(into, offset, length);
    if (clock.instant().isAfter(deadline)) {
      throw new IOException("The upload takes too long");
    }
    if (read < 0) {
      if (tracks.contentType() == null) {
        throw unsupported();
      }
      whole = true;
      return -1;
    }
    size += read;
    if (size > maxBytes) {
      throw tooLarge(maxBytes);
    }
    tracks.add(into, offset, read);
    if (tracks.broken()) {
      throw unsupported();
    }
    return read;
  }

  /** The content type of the file, read to its end. */
  public String contentType() {
    String contentType = tracks.contentType();
    if (!whole || contentType == null) {
      throw new IllegalStateException("The video isn't read to its end");
    }
    return contentType;
  }

  private static ApiException unsupported() {
    return new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "link.video_unsupported");
  }
}
