package io.github.aborgatin.familyapp.files;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.lang.Nullable;

/**
 * The {@code videos} settings of {@code application.yml} (ADR-0015): the Links' Kept videos have a
 * bucket, an API token and an encryption key of their own, by the same rules as the Documents'
 * ({@link StoreSettings}).
 *
 * @param encryptionKey {@code VIDEOS_ENCRYPTION_KEY}
 * @param folder {@code VIDEOS_FOLDER}, for local runs
 * @param s3 {@code VIDEOS_S3_*}, production's bucket
 */
@ConfigurationProperties("videos")
record VideosProperties(
    @Nullable String encryptionKey, @Nullable String folder, @Nullable Bucket s3) {

  StoreSettings settings() {
    return StoreSettings.of("VIDEOS", encryptionKey, folder, s3);
  }
}
