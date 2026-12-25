package io.github.aborgatin.familyapp.links;

/**
 * What became of getting a Link's video from its source, as the Members see it (ticket #268);
 * {@code null} on the Link when it was never tried, nothing is known yet, or the video is there.
 * The web app shows nothing for a state it doesn't know.
 */
enum VideoState {
  /** A Member asked for it; whether it is a video isn't known yet. */
  CHECKING,
  /**
   * It is a video, and the downloader is at it, or will be again; or the app itself, of a source
   * whose videos it gets ({@link PostVideos}).
   */
  DOWNLOADING,
  /** The server's downloader failed, and the one at home hasn't got to it yet (ticket #269). */
  WAITING_FOR_HOME,
  /** Longer than {@link VideoDownloads#MAX_LENGTH}: only when a Member asks. */
  LONG,
  /** Larger than a video may be. */
  TOO_LARGE,
  FAILED,
  /** The source has no video there: the app says nothing of one. */
  NOT_VIDEO
}
