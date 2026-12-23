package io.github.aborgatin.familyapp.links.downloader;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The key of the downloader on the server (spec #235, ticket #268), set by the operator ({@code
 * DOWNLOADER_SERVER_KEY}); without one the downloader is off. Only its SHA-256 is held, compared in
 * constant time.
 */
@Component
public class DownloaderKeys {

  /** {@code openssl rand -base64 32} gives 44. */
  private static final int MIN_LENGTH = 32;

  @Nullable private final byte[] serverKey;

  public DownloaderKeys(@Value("${links.downloader.server-key}") String serverKey) {
    String key = serverKey.strip();
    if (!key.isEmpty() && key.length() < MIN_LENGTH) {
      throw new IllegalStateException(
          "DOWNLOADER_SERVER_KEY is too short: generate one with `openssl rand -base64 32`,"
              + " or leave it blank to keep the downloader off");
    }
    this.serverKey = key.isEmpty() ? null : hash(key);
  }

  /** Whether there is a downloader at all: jobs, their states and «Скачать». */
  public boolean enabled() {
    return serverKey != null;
  }

  /** Whether this is the downloader's key; never while it is off. */
  boolean matches(String key) {
    return serverKey != null && MessageDigest.isEqual(serverKey, hash(key));
  }

  private static byte[] hash(String key) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform has SHA-256", e);
    }
  }
}
