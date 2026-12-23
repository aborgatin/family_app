package io.github.aborgatin.familyapp.sync;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/**
 * The name-based id of a row that exists at most once per something (sync.md "Client UUIDs"), as
 * every device makes it ({@code nameBasedId} in the web's {@code shared/sync}), so a write from the
 * server and one from a phone are the same row.
 */
public final class NameBasedId {

  private NameBasedId() {}

  /** The UUID v5 (RFC 9562) of {@code name}, as UTF-8, in {@code namespace}. */
  public static UUID of(UUID namespace, String name) {
    MessageDigest sha1;
    try {
      sha1 = MessageDigest.getInstance("SHA-1");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
    sha1.update(
        ByteBuffer.allocate(16)
            .putLong(namespace.getMostSignificantBits())
            .putLong(namespace.getLeastSignificantBits())
            .array());
    byte[] hash = sha1.digest(name.getBytes(StandardCharsets.UTF_8));
    hash[6] = (byte) ((hash[6] & 0x0f) | 0x50); // version 5
    hash[8] = (byte) ((hash[8] & 0x3f) | 0x80); // the RFC variant
    ByteBuffer id = ByteBuffer.wrap(hash, 0, 16);
    return new UUID(id.getLong(), id.getLong());
  }
}
