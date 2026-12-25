package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.links.VideoDownloads.Job;
import io.github.aborgatin.familyapp.links.downloader.Downloader;
import io.github.aborgatin.familyapp.links.video.CheckedVideo;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * All a downloader can do about videos (spec #235, ticket #268), and with {@link
 * DownloaderPagesController} all its key opens ({@code links.downloader.DownloaderSecurityConfig}):
 * take a job and say what became of it, under the id the job was taken with. {@code 410} says that
 * the job is no longer its: nothing it does counts, so it stops. The program is {@code downloader/}
 * at the repo root; backend.md "links" has the contract.
 */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/downloader/jobs")
class DownloaderController {

  private final VideoDownloads downloads;
  private final KeptVideos videos;

  DownloaderController(VideoDownloads downloads, KeptVideos videos) {
    this.downloads = downloads;
    this.videos = videos;
  }

  /**
   * A job: nothing about the Member, the Folder, the title or the note.
   *
   * @param maxSeconds the longest video to download; {@code null} when a Member lifted the limit
   */
  record TakenJob(UUID id, String address, @Nullable Long maxSeconds, long maxBytes) {}

  record Going(boolean video) {}

  /** How a job ends without a video. */
  enum Result {
    NOT_VIDEO(VideoState.NOT_VIDEO),
    LONG(VideoState.LONG),
    TOO_LARGE(VideoState.TOO_LARGE),
    /** Refused by the site, or broken: the video isn't to be had. */
    FAILED(VideoState.FAILED),
    /** The site wasn't reached: tried again later ({@link VideoDownloads#unreached}). */
    NO_CONNECTION(null);

    @Nullable private final VideoState state;

    Result(@Nullable VideoState state) {
      this.state = state;
    }
  }

  record Ended(@Nullable Result result) {}

  /** The next job, or {@code 204}. */
  @PostMapping
  ResponseEntity<TakenJob> take(@AuthenticationPrincipal Downloader downloader) {
    return downloads
        .take(downloader)
        .map(job -> ResponseEntity.ok(answer(job)))
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  private TakenJob answer(Job job) {
    Long maxSeconds = job.anyLength() ? null : VideoDownloads.MAX_LENGTH.toSeconds();
    return new TakenJob(job.id(), job.address(), maxSeconds, videos.maxBytes());
  }

  @PostMapping("/{jobId}/going")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void going(
      @AuthenticationPrincipal Downloader downloader,
      @PathVariable UUID jobId,
      @RequestBody Going going) {
    if (!downloads.going(downloader, jobId, going.video())) {
      throw gone();
    }
  }

  /** The same answer when it comes late or twice, and then changes nothing. */
  @PostMapping("/{jobId}/result")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void result(
      @AuthenticationPrincipal Downloader downloader,
      @PathVariable UUID jobId,
      @RequestBody Ended ended) {
    if (ended.result() == null) {
      throw invalid();
    }
    VideoState state = ended.result().state;
    if (state == null) {
      downloads.unreached(downloader, jobId);
    } else {
      downloads.ended(downloader, jobId, state);
    }
  }

  /**
   * The video, as the request's body. It is checked as a Member's upload is ({@link KeptVideos}),
   * and a file refused for good ends the job here, whether or not the answer reaches the
   * downloader.
   */
  @PostMapping("/{jobId}/video")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void video(
      @AuthenticationPrincipal Downloader downloader,
      @PathVariable UUID jobId,
      HttpServletRequest request) {
    if (!downloads.isRunning(downloader, jobId)) {
      throw gone();
    }
    try {
      if (request.getContentLengthLong() > videos.maxBytes()) {
        throw CheckedVideo.tooLarge(videos.maxBytes());
      }
      if (!videos.storeDownload(
          downloader,
          request.getInputStream(),
          video -> downloads.arrived(downloader, jobId, video))) {
        throw gone();
      }
    } catch (ApiException refused) {
      if (refused.status() == HttpStatus.PAYLOAD_TOO_LARGE) {
        downloads.ended(downloader, jobId, VideoState.TOO_LARGE);
      } else if (refused.status() == HttpStatus.UNSUPPORTED_MEDIA_TYPE) {
        downloads.ended(downloader, jobId, VideoState.FAILED);
      }
      throw refused;
    } catch (IOException e) { // The upload broke off: the job goes on.
      throw invalid();
    }
  }

  static ApiException gone() {
    return new ApiException(HttpStatus.GONE, "downloader_job.gone");
  }

  static ApiException invalid() {
    return new ApiException(HttpStatus.BAD_REQUEST, "request.invalid");
  }
}
