package io.github.aborgatin.familyapp.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore.Read;
import io.github.aborgatin.familyapp.files.LargeEncryptedFiles.Stored;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.util.Arrays;
import java.util.Optional;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Files encrypted in chunks (ADR-0015), on a store in memory whose objects a test can tamper. */
class LargeEncryptedFilesTest {

  private static final int CHUNK = 1024 * 1024;
  private static final int SEALED = 12 + CHUNK + 16;
  private static final String KEY = "links/a";

  private final InMemoryLargeFileStore store = new InMemoryLargeFileStore();
  private final LargeEncryptedFiles files =
      new LargeEncryptedFiles(
          store,
          new VideosProperties("dGVzdHMtb25seS12aWRlb3Mta2V5LS0tLTMyLWJ5dGU=", "unused", null));

  @ParameterizedTest
  @ValueSource(ints = {0, 1, CHUNK - 1, CHUNK, CHUNK + 1, 2 * CHUNK - 1, 2 * CHUNK, 2 * CHUNK + 1})
  void aFileOfAnySizeComesBackWhole(int size) throws IOException {
    byte[] file = bytes(size);

    Stored stored = put(KEY, file);

    assertThat(stored).isEqualTo(new Stored(size, CHUNK));
    assertThat(read(KEY, stored, 0, size)).isEqualTo(file);
    // A nonce, the ciphertext and a tag for each chunk, nothing else.
    int chunks = Math.max(1, (size + CHUNK - 1) / CHUNK);
    assertThat(store.object(KEY))
        .hasValueSatisfying(o -> assertThat(o).hasSize(size + 28 * chunks));
  }

  @Test
  void theStoreNeverSeesTheFileAndTwoOfOneAreNotTheSame() throws IOException {
    byte[] file = new byte[3 * CHUNK]; // All zeros: equal chunks would show.
    put(KEY, file);
    byte[] first = store.object(KEY).orElseThrow();
    put(KEY, file);
    byte[] second = store.object(KEY).orElseThrow();

    assertThat(chunk(first, 0)).isNotEqualTo(chunk(first, 1)).isNotEqualTo(chunk(second, 0));
    assertThat(Arrays.copyOf(first, 12)).isNotEqualTo(Arrays.copyOf(second, 12));
  }

  @ParameterizedTest
  @CsvSource({
    "0, 1, 0, 0", // the first bytes, as an iPhone asks first
    "0, 1048576, 0, 0",
    "1048575, 2, 0, 1", // across an edge
    "1048576, 10, 1, 1",
    "1500000, 1645731, 1, 3",
    "3145728, 5, 3, 3", // the end
    "0, 3145733, 0, 3",
  })
  void aRangeReadsOnlyTheChunksItTouches(int from, int length, int firstChunk, int lastChunk)
      throws IOException {
    byte[] file = bytes(3 * CHUNK + 5);
    Stored stored = put(KEY, file);
    store.forgetReads();

    assertThat(read(KEY, stored, from, length))
        .isEqualTo(Arrays.copyOfRange(file, from, from + length));

    assertThat(store.reads())
        .containsExactlyElementsOf(
            IntStream.rangeClosed(firstChunk, lastChunk)
                .mapToObj(n -> new Read(KEY, (long) n * SEALED, n == 3 ? 5 + 28 : SEALED))
                .toList());
  }

  @Test
  void aChunkIsFetchedOnlyWhenItsBytesAreWanted() throws IOException {
    Stored stored = put(KEY, bytes(3 * CHUNK));
    store.forgetReads();

    try (InputStream file = files.open(KEY, stored, 0, stored.size()).orElseThrow()) {
      assertThat(file.readNBytes(CHUNK)).hasSize(CHUNK);
      assertThat(store.reads()).hasSize(1);
      assertThat(file.read()).isNotNegative();
      assertThat(store.reads()).hasSize(2);
    }
  }

  @Test
  void aRangeOutsideTheFileIsRefused() throws IOException {
    Stored stored = put(KEY, bytes(10));

    assertThatThrownBy(() -> files.open(KEY, stored, 5, 6))
        .isInstanceOf(IndexOutOfBoundsException.class);
  }

  @Test
  void chunksSwappedFailToDecrypt() throws IOException {
    Stored stored = put(KEY, bytes(3 * CHUNK));
    byte[] object = store.object(KEY).orElseThrow();
    store.replace(KEY, joined(chunk(object, 1), chunk(object, 0), chunk(object, 2)));

    fails(KEY, stored, 0);
    fails(KEY, stored, CHUNK);
    assertThat(read(KEY, stored, 2 * CHUNK, CHUNK)).hasSize(CHUNK);
  }

  @Test
  void aChunkRepeatedInAnothersPlaceFailsToDecrypt() throws IOException {
    Stored stored = put(KEY, bytes(3 * CHUNK));
    byte[] object = store.object(KEY).orElseThrow();
    store.replace(KEY, joined(chunk(object, 0), chunk(object, 0), chunk(object, 2)));

    fails(KEY, stored, CHUNK);
  }

  @Test
  void aChunkOfAnotherFileFailsToDecrypt() throws IOException {
    Stored stored = put(KEY, bytes(3 * CHUNK));
    put("links/b", bytes(3 * CHUNK));
    byte[] object = store.object(KEY).orElseThrow();
    byte[] other = store.object("links/b").orElseThrow();
    store.replace(KEY, joined(chunk(object, 0), chunk(other, 1), chunk(object, 2)));

    fails(KEY, stored, CHUNK);
    store.replace(KEY, other);
    fails(KEY, stored, 0);
  }

  @Test
  void aFileCutShortFailsToDecrypt() throws IOException {
    Stored stored = put(KEY, bytes(3 * CHUNK));
    byte[] object = store.object(KEY).orElseThrow();
    store.replace(KEY, Arrays.copyOf(object, 2 * SEALED));

    fails(KEY, stored, 2 * CHUNK);
    // Also when it is said to be that short: the last chunk left isn't the file's last.
    fails(KEY, new Stored(2 * CHUNK, CHUNK), CHUNK);
    store.replace(KEY, Arrays.copyOf(object, object.length - 1));
    fails(KEY, stored, 2 * CHUNK);
  }

  @Test
  void aFileMadeLongerFailsToDecrypt() throws IOException {
    put(KEY, bytes(CHUNK));
    byte[] object = store.object(KEY).orElseThrow();
    store.replace(KEY, joined(object, object));

    fails(KEY, new Stored(2 * CHUNK, CHUNK), 0);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 12, 500_000, SEALED - 1})
  void aChangedByteFailsToDecrypt(int place) throws IOException {
    Stored stored = put(KEY, bytes(2 * CHUNK));
    byte[] object = store.object(KEY).orElseThrow();
    object[place] ^= 1;
    store.replace(KEY, object);

    fails(KEY, stored, 0);
  }

  @Test
  void aMissingObjectIsEmpty() throws IOException {
    Stored stored = put(KEY, bytes(10));
    files.delete(KEY);

    assertThat(files.open(KEY, stored, 0, 10)).isEmpty();
  }

  @Test
  void aFileThatStopsArrivingLeavesNothing() {
    InputStream away =
        new InputStream() {
          @Override
          public int read() throws IOException {
            throw new IOException("The client went away");
          }

          @Override
          public int read(byte[] into, int offset, int length) throws IOException {
            return read();
          }
        };
    InputStream broken =
        new SequenceInputStream(new ByteArrayInputStream(bytes(5 * CHUNK / 2)), away);

    assertThatIOException().isThrownBy(() -> files.put(KEY, broken));

    assertThat(store.keys()).isEmpty();
  }

  /** 3 GB: more than one array, or the tests' heap, can hold. */
  @Test
  void aFileFarLargerThanTheMemoryIsNeverHeldWhole() throws IOException {
    long size = 3L * 1024 * CHUNK;
    assertThat(Runtime.getRuntime().maxMemory()).isLessThan(size);
    long[] written = new long[2];
    LargeFileStore counting =
        new LargeFileStore() {
          @Override
          public Writing write(String key) {
            return new Writing() {
              @Override
              public void write(byte[] bytes) {
                written[0] += bytes.length;
                written[1] = Math.max(written[1], bytes.length);
              }

              @Override
              public void finish() {}

              @Override
              public void close() {}
            };
          }

          @Override
          public Optional<byte[]> read(String key, long from, int length) {
            return Optional.empty();
          }

          @Override
          public void delete(String key) {}
        };
    InputStream zeros =
        new InputStream() {
          private long left = size;

          @Override
          public int read() {
            return left-- > 0 ? 0 : -1;
          }

          @Override
          public int read(byte[] into, int offset, int length) {
            int read = (int) Math.min(length, left);
            left -= read;
            return read == 0 && length > 0 ? -1 : read;
          }
        };

    Stored stored =
        new LargeEncryptedFiles(
                counting,
                new VideosProperties("dGVzdHMtb25seS12aWRlb3Mta2V5LS0tLTMyLWJ5dGU=", "x", null))
            .put(KEY, zeros);

    assertThat(stored.size()).isEqualTo(size);
    assertThat(written).containsExactly(size + 3L * 1024 * 28, SEALED);
  }

  private Stored put(String key, byte[] file) throws IOException {
    return files.put(key, new ByteArrayInputStream(file));
  }

  private byte[] read(String key, Stored stored, long from, long length) throws IOException {
    try (InputStream file = files.open(key, stored, from, length).orElseThrow()) {
      return file.readAllBytes();
    }
  }

  private void fails(String key, Stored stored, long from) {
    assertThatIOException().isThrownBy(() -> read(key, stored, from, 1));
  }

  private static byte[] chunk(byte[] object, int number) {
    return Arrays.copyOfRange(
        object, number * SEALED, Math.min((number + 1) * SEALED, object.length));
  }

  private static byte[] joined(byte[]... chunks) {
    ByteArrayOutputStream joined = new ByteArrayOutputStream();
    for (byte[] chunk : chunks) {
      joined.writeBytes(chunk);
    }
    return joined.toByteArray();
  }

  private static byte[] bytes(int size) {
    byte[] bytes = new byte[size];
    new Random(size).nextBytes(bytes);
    return bytes;
  }
}
