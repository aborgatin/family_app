package io.github.aborgatin.familyapp.files;

import java.util.Optional;

/**
 * Where files too large to hold in memory live (ADR-0015): objects by key, written piece by piece
 * and read by ranges. As with {@link FileStore}, it only ever sees ciphertext ({@link
 * LargeEncryptedFiles} is above it), and throws an unchecked exception when the store itself fails.
 */
interface LargeFileStore {

  /** Starts writing the object; nobody sees it before {@link Writing#finish}. */
  Writing write(String key);

  /**
   * The object's bytes from {@code from}, {@code length} of them or as many as there are (none past
   * its end); empty when there is no object.
   */
  Optional<byte[]> read(String key, long from, int length);

  /**
   * Deletes the object under {@code key} and what an unfinished writing of it left behind; neither
   * being there is not an error.
   */
  void delete(String key);

  /** An object being written. Closed without {@link #finish}, it leaves nothing. */
  interface Writing extends AutoCloseable {

    /** Adds the bytes, which the caller may change afterwards. */
    void write(byte[] bytes);

    /** The object is whole, and there from now on. */
    void finish();

    @Override
    void close();
  }
}
