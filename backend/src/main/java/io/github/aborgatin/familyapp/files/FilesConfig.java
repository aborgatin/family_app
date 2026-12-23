package io.github.aborgatin.familyapp.files;

import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The stores the configuration selects, each by the same rule: a folder when {@code
 * DOCUMENTS_FOLDER} / {@code VIDEOS_FOLDER} is set (local development), otherwise the bucket of the
 * {@code DOCUMENTS_S3_*} / {@code VIDEOS_S3_*} settings (production, Cloudflare R2), which {@link
 * StoreSettings} then requires.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({FilesProperties.class, VideosProperties.class})
class FilesConfig {

  private static final Logger log = LoggerFactory.getLogger(FilesConfig.class);

  @Bean
  FileStore fileStore(FilesProperties properties) {
    StoreSettings settings = properties.settings();
    if (settings.folder().isPresent()) {
      log.info("Files are stored in the folder {}", settings.folder().get());
      return new FolderFileStore(settings.folder().get());
    }
    Bucket bucket = Objects.requireNonNull(settings.bucket());
    log.info("Files are stored in the bucket {}", bucket);
    return new S3FileStore(bucket);
  }

  @Bean
  LargeFileStore largeFileStore(VideosProperties properties) {
    StoreSettings settings = properties.settings();
    if (settings.folder().isPresent()) {
      log.info("Videos are stored in the folder {}", settings.folder().get());
      return new FolderLargeFileStore(settings.folder().get());
    }
    Bucket bucket = Objects.requireNonNull(settings.bucket());
    log.info("Videos are stored in the bucket {}", bucket);
    return new S3LargeFileStore(bucket);
  }
}
