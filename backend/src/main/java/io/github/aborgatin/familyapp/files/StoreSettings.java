package io.github.aborgatin.familyapp.files;

import java.nio.file.Path;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.lang.Nullable;

/**
 * The checked settings of one store of encrypted files, the Documents' ({@link FilesProperties}) or
 * the videos' ({@link VideosProperties}): both follow the same rules. The encryption key is
 * required, 32 bytes in base64; so is every value of the bucket, stripped, unless a folder keeps
 * the files. Otherwise the app does not start, and the message names the variable.
 *
 * @param encryptionKey the AES-256 key
 * @param folder where the files are kept locally, when one is configured (blank is none)
 * @param bucket the bucket of production; {@code null} only with a folder
 */
record StoreSettings(SecretKey encryptionKey, Optional<Path> folder, @Nullable Bucket bucket) {

  private static final String HOW_TO_GENERATE = " Generate one with `openssl rand -base64 32`.";

  /** The settings of the variables that start with {@code prefix} ({@code DOCUMENTS}). */
  static StoreSettings of(
      String prefix, @Nullable String encryptionKey, @Nullable String folder, @Nullable Bucket s3) {
    String keyVariable = prefix + "_ENCRYPTION_KEY";
    if (isBlank(encryptionKey)) {
      throw new IllegalArgumentException(keyVariable + " is required." + HOW_TO_GENERATE);
    }
    byte[] keyBytes = decoded(encryptionKey);
    if (keyBytes.length != 32) {
      throw new IllegalArgumentException(
          keyVariable + " must be 32 bytes in base64." + HOW_TO_GENERATE);
    }
    SecretKey key = new SecretKeySpec(keyBytes, "AES");
    if (!isBlank(folder)) {
      return new StoreSettings(key, Optional.of(Path.of(folder)), null);
    }
    Bucket given = s3 == null ? new Bucket(null, null, null, null) : s3;
    return new StoreSettings(
        key,
        Optional.empty(),
        new Bucket(
            required(prefix + "_S3_ENDPOINT", given.endpoint()),
            required(prefix + "_S3_BUCKET", given.name()),
            required(prefix + "_S3_ACCESS_KEY_ID", given.accessKeyId()),
            required(prefix + "_S3_SECRET_ACCESS_KEY", given.secretAccessKey())));
  }

  private static String required(String variable, @Nullable String value) {
    if (isBlank(value)) {
      throw new IllegalArgumentException(
          variable + " is required (the bucket files are stored in).");
    }
    return value.strip();
  }

  private static boolean isBlank(@Nullable String value) {
    return value == null || value.isBlank();
  }

  /** The key's bytes; none when it is not base64. */
  private static byte[] decoded(String key) {
    try {
      return Base64.getDecoder().decode(key.strip());
    } catch (IllegalArgumentException e) {
      return new byte[0];
    }
  }
}
