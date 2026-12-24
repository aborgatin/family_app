package io.github.aborgatin.familyapp.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import software.amazon.awssdk.services.s3.S3Client;

/** The videos' production store (ADR-0015) against a real S3-compatible server ({@link Minio}). */
@Testcontainers
class S3LargeFileStoreTest {

  private static final String BUCKET = "videos";
  private static final String KEY = "links/a";

  @Container static final MinIOContainer minio = Minio.container();

  private S3LargeFileStore store;
  private S3Client s3;

  @BeforeAll
  static void createTheBucket() throws Exception {
    Minio.createBucket(minio, BUCKET);
  }

  @BeforeEach
  void open() {
    store = new S3LargeFileStore(Minio.bucket(minio, BUCKET));
    s3 = Minio.bucket(minio, BUCKET).client().build();
    store.delete(KEY);
  }

  @AfterEach
  void close() {
    store.close();
    s3.close();
  }

  /** Written in pieces that fit no part, over two whole parts and a bit. */
  @Test
  void anObjectOfSeveralPartsIsReadByRanges() {
    byte[] object = write(2 * S3LargeFileStore.PART_BYTES + 1000);

    assertThat(store.read(KEY, 0, object.length)).hasValue(object);
    int edge = S3LargeFileStore.PART_BYTES;
    assertThat(store.read(KEY, edge - 5, 10))
        .hasValue(Arrays.copyOfRange(object, edge - 5, edge + 5));
    assertThat(store.read(KEY, object.length - 3, 10))
        .hasValue(Arrays.copyOfRange(object, object.length - 3, object.length));
    assertThat(store.read(KEY, object.length, 10)).hasValue(new byte[0]);
  }

  @Test
  void exactlyOnePartAndLessThanOneAreWholeToo() {
    byte[] one = write(S3LargeFileStore.PART_BYTES);
    assertThat(store.read(KEY, 0, one.length + 1)).hasValue(one);

    byte[] small = write(7);
    assertThat(store.read(KEY, 0, 100)).hasValue(small);
  }

  @Test
  void anUnfinishedWritingLeavesNeitherAnObjectNorParts() {
    try (LargeFileStore.Writing writing = store.write(KEY)) {
      writing.write(new byte[S3LargeFileStore.PART_BYTES + 1]);
      assertThat(unfinished()).isEqualTo(1);
    }

    assertThat(store.read(KEY, 0, 1)).isEmpty();
    assertThat(unfinished()).isZero();
  }

  /** The app was stopped while it wrote: nothing closed the writing. */
  @Test
  @SuppressWarnings("resource") // Left open, as by a crash.
  void aDeleteAlsoClearsWhatACrashLeftOfAWriting() {
    store.write(KEY).write(new byte[S3LargeFileStore.PART_BYTES + 1]);
    store.write("links/another").write(new byte[1]);
    assertThat(unfinished()).isEqualTo(1);

    store.delete(KEY);

    assertThat(unfinished()).isZero();
  }

  @Test
  void aDeletedObjectIsGoneAndDeletingAMissingOneIsNotAnError() {
    write(10);

    store.delete(KEY);

    assertThat(store.read(KEY, 0, 1)).isEmpty();
    store.delete(KEY);
  }

  @Test
  void aStoreThatFailsThrowsRatherThanReportingTheObjectMissing() {
    try (S3LargeFileStore noBucket = new S3LargeFileStore(Minio.bucket(minio, "no-such-bucket"))) {
      assertThatThrownBy(() -> noBucket.read(KEY, 0, 1)).isInstanceOf(RuntimeException.class);
      assertThatThrownBy(() -> noBucket.write(KEY)).isInstanceOf(RuntimeException.class);
      assertThatThrownBy(() -> noBucket.delete(KEY)).isInstanceOf(RuntimeException.class);
    }
  }

  private byte[] write(int size) {
    byte[] object = new byte[size];
    new Random(size).nextBytes(object);
    try (LargeFileStore.Writing writing = store.write(KEY)) {
      int piece = 1_048_604;
      for (int at = 0; at < size; at += piece) {
        writing.write(Arrays.copyOfRange(object, at, Math.min(at + piece, size)));
      }
      writing.finish();
    }
    return object;
  }

  private long unfinished() {
    return s3.listMultipartUploads(request -> request.bucket(BUCKET).prefix(KEY)).uploads().size();
  }
}
