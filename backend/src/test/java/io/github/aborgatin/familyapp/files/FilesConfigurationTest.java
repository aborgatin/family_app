package io.github.aborgatin.familyapp.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.aborgatin.familyapp.FamilyAppApplication;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.testcontainers.containers.MinIOContainer;

/**
 * The files' settings (spec #128, Configuration): {@code DOCUMENTS_ENCRYPTION_KEY} is required and
 * must be 32 bytes in base64, so the app does not start without one; {@code DOCUMENTS_FOLDER} keeps
 * the files, encrypted, in a folder (local development); without it the {@code DOCUMENTS_S3_*}
 * settings are required and keep them in a bucket (production, ticket #135). Tests get a test key
 * from {@code src/test/resources/config}; these start the app again with a setting blanked or
 * changed.
 */
@SpringBootTest
@Import(PostgresTestcontainer.class)
class FilesConfigurationTest {

  @Autowired JdbcConnectionDetails postgres;

  @Test
  void theAppDoesNotStartWithoutAnEncryptionKey() {
    assertThatThrownBy(() -> start("--DOCUMENTS_ENCRYPTION_KEY=").close())
        .satisfies(e -> assertThat(messages(e)).contains("DOCUMENTS_ENCRYPTION_KEY is required."));
  }

  @Test
  void theEncryptionKeyIs32BytesInBase64() {
    for (String key : new String[] {"c2hvcnQ=", "not base64 at all"}) {
      assertThatThrownBy(() -> start("--DOCUMENTS_ENCRYPTION_KEY=" + key).close())
          .as(key)
          .satisfies(
              e ->
                  assertThat(messages(e))
                      .contains("DOCUMENTS_ENCRYPTION_KEY must be 32 bytes in base64."));
    }
  }

  @Test
  void withoutAFolderTheAppDoesNotStartWithABlankS3Setting() {
    for (String variable :
        new String[] {
          "DOCUMENTS_S3_ENDPOINT",
          "DOCUMENTS_S3_BUCKET",
          "DOCUMENTS_S3_ACCESS_KEY_ID",
          "DOCUMENTS_S3_SECRET_ACCESS_KEY"
        }) {
      assertThatThrownBy(() -> start("--" + variable + "= ").close())
          .as(variable)
          .satisfies(e -> assertThat(messages(e)).contains(variable + " is required"));
    }
  }

  /** The videos' settings follow the same rules (ADR-0015), and neither stands in for the other. */
  @Test
  void theVideosHaveAKeyAndABucketOfTheirOwn() {
    assertThatThrownBy(() -> start("--VIDEOS_ENCRYPTION_KEY=").close())
        .satisfies(e -> assertThat(messages(e)).contains("VIDEOS_ENCRYPTION_KEY is required."));
    assertThatThrownBy(() -> start("--VIDEOS_ENCRYPTION_KEY=c2hvcnQ=").close())
        .satisfies(
            e ->
                assertThat(messages(e))
                    .contains("VIDEOS_ENCRYPTION_KEY must be 32 bytes in base64."));
    for (String variable :
        new String[] {
          "VIDEOS_S3_ENDPOINT",
          "VIDEOS_S3_BUCKET",
          "VIDEOS_S3_ACCESS_KEY_ID",
          "VIDEOS_S3_SECRET_ACCESS_KEY"
        }) {
      assertThatThrownBy(() -> start("--" + variable + "= ").close())
          .as(variable)
          .satisfies(e -> assertThat(messages(e)).contains(variable + " is required"));
    }
  }

  @Test
  void aFolderKeepsTheVideosEncrypted(@TempDir Path folder) throws Exception {
    byte[] start = "ftypmp42 Утренник".getBytes(StandardCharsets.UTF_8);
    byte[] file = Arrays.copyOf(start, LargeEncryptedFiles.CHUNK_BYTES + 10);
    file[file.length - 1] = 7;
    try (ConfigurableApplicationContext app =
        start("--VIDEOS_FOLDER=" + folder, "--VIDEOS_S3_ENDPOINT=")) {
      LargeEncryptedFiles files = app.getBean(LargeEncryptedFiles.class);

      LargeEncryptedFiles.Stored stored = files.put("links/a", new ByteArrayInputStream(file));

      try (InputStream read = files.open("links/a", stored, 0, file.length).orElseThrow()) {
        assertThat(read.readAllBytes()).isEqualTo(file);
      }
      try (InputStream end = files.open("links/a", stored, file.length - 3, 3).orElseThrow()) {
        assertThat(end.readAllBytes()).isEqualTo(new byte[] {0, 0, 7});
      }
      try (Stream<Path> kept = Files.walk(folder)) {
        assertThat(kept.filter(Files::isRegularFile).toList())
            .singleElement()
            .satisfies(
                path ->
                    assertThat(new String(Files.readAllBytes(path), StandardCharsets.ISO_8859_1))
                        .doesNotContain("ftyp"));
      }
      files.delete("links/a");
      assertThat(files.open("links/a", stored, 0, 1)).isEmpty();
    }
  }

  @Test
  void aFolderNeedsNoS3Settings(@TempDir Path folder) {
    try (ConfigurableApplicationContext app =
        start("--DOCUMENTS_FOLDER=" + folder, "--DOCUMENTS_S3_ENDPOINT=")) {
      assertThat(app.getBean(EncryptedFiles.class)).isNotNull();
    }
  }

  @Test
  void theS3SettingsKeepTheFilesEncryptedInTheBucket() throws Exception {
    try (MinIOContainer minio = Minio.container()) {
      minio.start();
      Minio.createBucket(minio, "family-documents");
      String key = "documents/" + UUID.randomUUID();
      byte[] file = "%PDF-1.7 Анализ крови".getBytes(StandardCharsets.UTF_8);

      try (ConfigurableApplicationContext app =
              start(
                  "--DOCUMENTS_S3_ENDPOINT=" + minio.getS3URL(),
                  "--DOCUMENTS_S3_BUCKET=family-documents",
                  "--DOCUMENTS_S3_ACCESS_KEY_ID=" + minio.getUserName(),
                  "--DOCUMENTS_S3_SECRET_ACCESS_KEY=" + minio.getPassword());
          S3FileStore bucket = Minio.store(minio, "family-documents")) {
        EncryptedFiles files = app.getBean(EncryptedFiles.class);
        files.put(key, file);

        assertThat(files.get(key)).hasValue(file);
        assertThat(bucket.get(key))
            .hasValueSatisfying(
                stored ->
                    assertThat(new String(stored, StandardCharsets.ISO_8859_1))
                        .doesNotContain("%PDF"));
      }
    }
  }

  @Test
  void aFolderKeepsTheFilesEncrypted(@TempDir Path folder) throws Exception {
    String key = "documents/" + UUID.randomUUID();
    byte[] file = "%PDF-1.7 Анализ крови".getBytes(StandardCharsets.UTF_8);

    try (ConfigurableApplicationContext app = start("--DOCUMENTS_FOLDER=" + folder)) {
      EncryptedFiles files = app.getBean(EncryptedFiles.class);
      files.put(key, file);

      assertThat(files.get(key)).hasValue(file);
      try (Stream<Path> stored = Files.walk(folder)) {
        assertThat(stored.filter(Files::isRegularFile).toList())
            .singleElement()
            .satisfies(
                path ->
                    assertThat(new String(Files.readAllBytes(path), StandardCharsets.ISO_8859_1))
                        .doesNotContain("%PDF"));
      }
      files.delete(key);
      assertThat(files.get(key)).isEmpty();
    }
  }

  private ConfigurableApplicationContext start(String... settings) {
    return new SpringApplicationBuilder(FamilyAppApplication.class)
        .web(WebApplicationType.NONE)
        .bannerMode(Banner.Mode.OFF)
        .logStartupInfo(false)
        .run(
            Stream.concat(
                    Stream.of(
                        "--DATASOURCE_URL=" + postgres.getJdbcUrl(),
                        "--DATASOURCE_USERNAME=" + postgres.getUsername(),
                        "--DATASOURCE_PASSWORD=" + postgres.getPassword()),
                    Stream.of(settings))
                .toArray(String[]::new));
  }

  /** Every message in the cause chain, as the startup failure prints them. */
  private static String messages(Throwable e) {
    return Stream.iterate(e, t -> t != null, Throwable::getCause)
        .map(String::valueOf)
        .reduce("", (a, b) -> a + "\n" + b);
  }
}
