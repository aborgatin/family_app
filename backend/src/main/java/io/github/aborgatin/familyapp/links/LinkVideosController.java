package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.links.video.VideoForm;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Links' Kept videos (ticket #267), which are not part of sync: uploading one from the app and
 * playing one. Which Link has one syncs, and removing one is a push.
 */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/links/videos")
class LinkVideosController {

  private static final Logger log = LoggerFactory.getLogger(LinkVideosController.class);

  private final Members members;
  private final KeptVideos videos;
  private final VideoDownloads downloads;

  LinkVideosController(Members members, KeptVideos videos, VideoDownloads downloads) {
    this.members = members;
    this.videos = videos;
    this.downloads = downloads;
  }

  record Limits(long maxBytes, boolean downloads) {}

  /**
   * What an upload may be, so that a device doesn't send in vain; and whether there is a
   * downloader, without which the app offers no «Скачать».
   */
  @GetMapping
  Limits limits() {
    return new Limits(videos.maxBytes(), downloads.enabled());
  }

  record Wanted(@Nullable String linkId) {}

  /**
   * «Скачать» and «Попробовать ещё раз»: has the downloader get the Link's video. The Link says how
   * it goes ({@link VideoState}); asking again meanwhile changes nothing.
   */
  @PostMapping("/downloads")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void download(@RequestBody Wanted wanted) {
    FieldErrors errors = new FieldErrors();
    UUID linkId = errors.requiredUuid("linkId", wanted.linkId());
    errors.throwIfAny();
    videos.askFor(Objects.requireNonNull(linkId), members.current().id());
  }

  /**
   * Takes a video ({@code multipart/form-data}, read as it arrives: {@link VideoForm}): with a
   * {@code folderId}, as a new Link {@code linkId} there, with {@code title} and {@code note} if
   * given; without, onto the Link {@code linkId}. The fields come before the {@code file}.
   */
  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  void upload(HttpServletRequest request) {
    UUID memberId = members.current().id();
    VideoForm.read(
        request,
        videos.maxBytes(),
        form -> {
          FieldErrors errors = new FieldErrors();
          UUID linkId = errors.requiredUuid("linkId", form.field("linkId"));
          UUID folderId = errors.uuid("folderId", form.field("folderId"));
          errors.throwIfAny();
          if (folderId == null) {
            videos.addTo(Objects.requireNonNull(linkId), memberId, form.file());
            return;
          }
          NewVideoLink link =
              new NewVideoLink(
                  Objects.requireNonNull(linkId),
                  folderId,
                  form.field("title"),
                  form.field("note"));
          if (videos.canSaveAsLink(memberId, link)) {
            videos.saveAsLink(memberId, form.file(), () -> link);
          }
        });
  }

  /**
   * The video, whole or the one range asked for ({@code 206}), as an iPhone's player needs; a range
   * outside it is {@code 416}, and several at once are answered with the whole video, as HTTP
   * allows. Written piece by piece as the client takes it. No cache keeps it ({@code no-store}):
   * nothing of a Link stays after a logout.
   */
  @RequestMapping(
      path = "/{videoId}",
      method = {RequestMethod.GET, RequestMethod.HEAD})
  void play(
      @PathVariable UUID videoId,
      @RequestHeader(name = HttpHeaders.RANGE, required = false) @Nullable String range,
      HttpServletRequest request,
      HttpServletResponse response)
      throws IOException {
    KeptVideo video = videos.visible(videoId, members.current().id());
    long size = video.size();
    long from = 0;
    long to = size - 1;
    boolean part = false;
    response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
    response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    try {
      List<HttpRange> ranges = HttpRange.parseRanges(range);
      if (ranges.size() == 1) {
        from = ranges.get(0).getRangeStart(size);
        to = ranges.get(0).getRangeEnd(size);
        part = true;
      }
    } catch (IllegalArgumentException e) {
      from = size;
    }
    if (from > to) {
      response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + size);
      response.setStatus(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE.value());
      return;
    }
    long length = to - from + 1;
    boolean head = HttpMethod.HEAD.matches(request.getMethod());
    // Opened before the headers: a video the store has lost is still answered as an error.
    try (InputStream bytes =
        head ? InputStream.nullInputStream() : videos.read(video, from, length)) {
      response.setContentType(video.contentType());
      response.setContentLengthLong(length);
      if (part) {
        response.setStatus(HttpStatus.PARTIAL_CONTENT.value());
        response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes " + from + "-" + to + "/" + size);
      }
      send(videoId, bytes, response.getOutputStream());
    }
  }

  /** Sends the video piece by piece; returns early when the client goes away, as at every seek. */
  private static void send(UUID videoId, InputStream bytes, OutputStream client) {
    byte[] buffer = new byte[64 * 1024];
    while (true) {
      int read;
      try {
        read = bytes.read(buffer);
      } catch (IOException | RuntimeException e) {
        throw new BrokenVideo(videoId, e);
      }
      if (read < 0) {
        return;
      }
      try {
        client.write(buffer, 0, read);
      } catch (IOException e) {
        log.debug("The client went away from the video {}", videoId);
        return;
      }
    }
  }

  /** Keeps {@link BrokenVideo} from the app's own handler, which would write into the video. */
  @ExceptionHandler(BrokenVideo.class)
  void notAnswered(BrokenVideo broken) {
    throw broken;
  }

  /**
   * A later piece can't be read, when the answer has begun: no error can be sent any more. It
   * leaves the servlet unhandled, so Tomcat closes the connection and the player knows at once; had
   * this returned, the player would wait for the rest until the connection's own timeout.
   */
  static final class BrokenVideo extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private BrokenVideo(UUID videoId, Exception cause) {
      super("The rest of the video " + videoId + " can't be read", cause);
    }
  }
}
