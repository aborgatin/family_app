package io.github.aborgatin.familyapp.files;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.lang.Nullable;

/**
 * The {@code documents} settings of {@code application.yml} (spec #128, backend.md
 * "Configuration"), checked at startup by {@link StoreSettings}.
 *
 * @param encryptionKey {@code DOCUMENTS_ENCRYPTION_KEY}: the AES-256 key stored files are encrypted
 *     with, 32 bytes in base64
 * @param folder {@code DOCUMENTS_FOLDER}: when set, files are stored in this folder (local
 *     development, {@code scripts/dev.sh}); otherwise in the bucket of {@code s3}
 * @param s3 {@code DOCUMENTS_S3_*}: the S3-compatible bucket files are stored in (production,
 *     Cloudflare R2, ticket #135)
 */
@ConfigurationProperties("documents")
record FilesProperties(
    @Nullable String encryptionKey, @Nullable String folder, @Nullable Bucket s3) {

  StoreSettings settings() {
    return StoreSettings.of("DOCUMENTS", encryptionKey, folder, s3);
  }
}
