package io.github.aborgatin.familyapp.links.downloader;

/** Which downloader is asking: each has a key of its own ({@link DownloaderKeys}). */
public enum Downloader {
  /** Beside the app; always tries first. */
  SERVER,
  /** On a computer at home (ticket #269); gets what the server's couldn't. */
  HOME
}
