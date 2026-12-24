package io.github.aborgatin.familyapp.links.downloader;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The keys of the downloaders (spec #235), set by the operator: the server's (ticket #268, {@code
 * DOWNLOADER_SERVER_KEY}), without which there are no downloads at all, and the home one's (#269,
 * {@code DOWNLOADER_HOME_KEY}), without which what the server's can't get has failed. Only their
 * SHA-256 is held, compared in constant time.
 */
@Component
public class DownloaderKeys {

  /** {@code openssl rand -base64 32} gives 44. */
  private static final int MIN_LENGTH = 32;

  @Nullable private final byte[] serverKey;
  @Nullable private final byte[] homeKey;

  public DownloaderKeys(
      @Value("${links.downloader.server-key}") String serverKey,
      @Value("${links.downloader.home-key}") String homeKey) {
    this.serverKey = read("DOWNLOADER_SERVER_KEY", serverKey);
    this.homeKey = read("DOWNLOADER_HOME_KEY", homeKey);
    if (this.homeKey != null && MessageDigest.isEqual(this.homeKey, this.serverKey)) {
      throw new IllegalStateException(
          "DOWNLOADER_HOME_KEY is the same as DOWNLOADER_SERVER_KEY: generate another one with"
              + " `openssl rand -base64 32`");
    }
  }

  @Nullable
  private static byte[] read(String setting, String value) {
    String key = value.strip();
    if (!key.isEmpty() && key.length() < MIN_LENGTH) {
      throw new IllegalStateException(
          setting
              + " is too short: generate one with `openssl rand -base64 32`,"
              + " or leave it blank to keep that downloader off");
    }
    return key.isEmpty() ? null : hash(key);
  }

  /** Whether there are downloads at all: jobs, their states and «Скачать». */
  public boolean enabled() {
    return serverKey != null;
  }

  /** Whether a home downloader is set up too. */
  public boolean home() {
    return enabled() && homeKey != null;
  }

  /** Whose key this is, or empty; nobody's while downloads are off. */
  Optional<Downloader> whose(String key) {
    byte[] hash = hash(key);
    if (enabled() && MessageDigest.isEqual(serverKey, hash)) {
      return Optional.of(Downloader.SERVER);
    }
    return home() && MessageDigest.isEqual(homeKey, hash)
        ? Optional.of(Downloader.HOME)
        : Optional.empty();
  }

  private static byte[] hash(String key) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform has SHA-256", e);
    }
  }
}
