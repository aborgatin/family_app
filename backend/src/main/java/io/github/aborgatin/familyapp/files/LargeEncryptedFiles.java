package io.github.aborgatin.familyapp.files;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.springframework.stereotype.Component;

/**
 * Files too large to hold in memory, encrypted in chunks in the {@link LargeFileStore} (ADR-0015),
 * so that any part of one can be read without the rest: a Link's Kept video. Each chunk of {@link
 * #CHUNK_BYTES} of the file (the last may be shorter) is an AES-256-GCM message of its own with
 * {@code VIDEOS_ENCRYPTION_KEY}: a random 12-byte nonce, the ciphertext, the tag; they follow one
 * another in one object. The associated data is the object key, the chunk's number and whether it
 * is the last, so a chunk moved, swapped or taken from another file, and a file cut short, fail to
 * decrypt. At most two chunks of a file are in memory at once.
 */
@Component
public class LargeEncryptedFiles {

  static final int CHUNK_BYTES = 1024 * 1024;

  private static final String CIPHER = "AES/GCM/NoPadding";
  private static final int NONCE_BYTES = 12;
  private static final int TAG_BYTES = 16;
  private static final int SEAL_BYTES = NONCE_BYTES + TAG_BYTES;

  private final LargeFileStore store;
  private final SecretKey key;
  private final SecureRandom random = new SecureRandom();

  LargeEncryptedFiles(LargeFileStore store, VideosProperties properties) {
    this.store = store;
    this.key = properties.settings().encryptionKey();
  }

  /** What reading a stored file needs, for its module to keep: its size and its chunks', plain. */
  public record Stored(long size, int chunkSize) {}

  /**
   * Encrypts the file as it arrives and stores it under the object key. When reading {@code file}
   * or storing it fails, no object is left and the exception goes on.
   */
  public Stored put(String objectKey, InputStream file) throws IOException {
    try (LargeFileStore.Writing object = store.write(objectKey)) {
      long size = 0;
      byte[] chunk = file.readNBytes(CHUNK_BYTES);
      for (long number = 0; ; number++) {
        // Only a full chunk can have another after it.
        byte[] next = chunk.length < CHUNK_BYTES ? new byte[0] : file.readNBytes(CHUNK_BYTES);
        boolean last = next.length == 0;
        object.write(seal(objectKey, number, last, chunk));
        size += chunk.length;
        if (last) {
          break;
        }
        chunk = next;
      }
      object.finish();
      return new Stored(size, CHUNK_BYTES);
    }
  }

  /**
   * The {@code length} bytes of the file from {@code from}, all of them within it, decrypted while
   * they are read: only the chunks they touch are fetched, one at a time, the first of them here.
   * Empty when there is no object; an {@link IOException}, here or while reading, when a chunk is
   * not the one stored.
   */
  public Optional<InputStream> open(String objectKey, Stored stored, long from, long length)
      throws IOException {
    Objects.checkFromIndexSize(from, /* size= */ length, /* length= */ stored.size());
    long number = from / stored.chunkSize();
    Optional<byte[]> first = chunk(objectKey, stored, number);
    if (first.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(
        new Range(
            objectKey, stored, number, first.get(), (int) (from % stored.chunkSize()), length));
  }

  /**
   * Deletes the object and what an unfinished {@link #put} left of it. Unlike {@link
   * EncryptedFiles#delete} it throws when the store fails: these are too large to leave behind.
   */
  public void delete(String objectKey) {
    store.delete(objectKey);
  }

  private Optional<byte[]> chunk(String objectKey, Stored stored, long number) throws IOException {
    long start = number * stored.chunkSize();
    int plain = (int) Math.min(stored.chunkSize(), stored.size() - start);
    boolean last = start + plain == stored.size();
    Optional<byte[]> sealed =
        store.read(
            objectKey, number * (stored.chunkSize() + (long) SEAL_BYTES), plain + SEAL_BYTES);
    if (sealed.isEmpty()) {
      return Optional.empty();
    }
    if (sealed.get().length != plain + SEAL_BYTES) {
      throw new IOException("The file " + objectKey + " is cut short at chunk " + number);
    }
    return Optional.of(open(objectKey, number, last, sealed.get()));
  }

  private byte[] seal(String objectKey, long number, boolean last, byte[] chunk) {
    byte[] nonce = new byte[NONCE_BYTES];
    random.nextBytes(nonce);
    try {
      Cipher cipher = cipher(Cipher.ENCRYPT_MODE, nonce, objectKey, number, last);
      byte[] sealed = Arrays.copyOf(nonce, chunk.length + SEAL_BYTES);
      cipher.doFinal(chunk, 0, chunk.length, sealed, NONCE_BYTES);
      return sealed;
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Could not encrypt the file " + objectKey, e);
    }
  }

  private byte[] open(String objectKey, long number, boolean last, byte[] sealed)
      throws IOException {
    try {
      byte[] nonce = Arrays.copyOf(sealed, NONCE_BYTES);
      return cipher(Cipher.DECRYPT_MODE, nonce, objectKey, number, last)
          .doFinal(sealed, NONCE_BYTES, sealed.length - NONCE_BYTES);
    } catch (GeneralSecurityException e) {
      throw new IOException("Could not decrypt chunk " + number + " of " + objectKey, e);
    }
  }

  private Cipher cipher(int mode, byte[] nonce, String objectKey, long number, boolean last)
      throws GeneralSecurityException {
    Cipher cipher = Cipher.getInstance(CIPHER);
    cipher.init(mode, key, new GCMParameterSpec(TAG_BYTES * 8, nonce));
    byte[] name = objectKey.getBytes(StandardCharsets.UTF_8);
    // The number and the flag have a fixed length, so no two places give the same bytes.
    cipher.updateAAD(
        ByteBuffer.allocate(name.length + Long.BYTES + 1)
            .put(name)
            .putLong(number)
            .put((byte) (last ? 1 : 0))
            .flip());
    return cipher;
  }

  /** Part of a stored file, fetching the next chunk only once a byte of it is asked for. */
  private final class Range extends InputStream {

    private final String objectKey;
    private final Stored stored;
    private long number;
    private byte[] chunk;
    private int at;
    private long left;

    Range(String objectKey, Stored stored, long number, byte[] chunk, int at, long length) {
      this.objectKey = objectKey;
      this.stored = stored;
      this.number = number;
      this.chunk = chunk;
      this.at = at;
      this.left = length;
    }

    @Override
    public int read() throws IOException {
      byte[] one = new byte[1];
      return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
    }

    @Override
    public int read(byte[] into, int offset, int length) throws IOException {
      Objects.checkFromIndexSize(offset, length, into.length);
      if (length == 0) {
        return 0;
      }
      if (left == 0) {
        return -1;
      }
      if (at == chunk.length) {
        number++;
        chunk =
            chunk(objectKey, stored, number)
                .orElseThrow(() -> new IOException("The file " + objectKey + " is gone"));
        at = 0;
      }
      int read = (int) Math.min(Math.min(length, chunk.length - at), left);
      System.arraycopy(chunk, at, into, offset, read);
      at += read;
      left -= read;
      return read;
    }
  }
}
