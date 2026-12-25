package io.github.aborgatin.familyapp.files;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Files kept encrypted in the {@link FileStore}, each an object under a key its module chooses,
 * with a prefix of the module's own ({@code documents/}, {@code recipe-covers/}, {@code
 * link-pictures/}, {@code post-pictures/}; ADR-0010, ADR-0016): AES-256-GCM with {@code
 * DOCUMENTS_ENCRYPTION_KEY}, a random 12-byte nonce for each file, stored in front of the
 * ciphertext in the same object. The object key is the GCM associated data, so an object copied
 * under another key does not decrypt.
 */
@Component
public class EncryptedFiles {

  private static final Logger log = LoggerFactory.getLogger(EncryptedFiles.class);
  private static final String CIPHER = "AES/GCM/NoPadding";
  private static final int NONCE_BYTES = 12;
  private static final int TAG_BITS = 128;

  private final FileStore store;
  private final SecretKey key;
  private final SecureRandom random = new SecureRandom();

  EncryptedFiles(FileStore store, FilesProperties properties) {
    this.store = store;
    this.key = properties.settings().encryptionKey();
  }

  /** Encrypts the file and stores it under the object key, replacing any already there. */
  public void put(String objectKey, byte[] file) {
    byte[] nonce = new byte[NONCE_BYTES];
    random.nextBytes(nonce);
    try {
      Cipher cipher = Cipher.getInstance(CIPHER);
      cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
      cipher.updateAAD(objectKey.getBytes(StandardCharsets.UTF_8));
      byte[] sealed = cipher.doFinal(file);
      byte[] object = Arrays.copyOf(nonce, NONCE_BYTES + sealed.length);
      System.arraycopy(sealed, 0, object, NONCE_BYTES, sealed.length);
      store.put(objectKey, object);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Could not encrypt the file " + objectKey, e);
    }
  }

  /** The file under the object key, decrypted; empty when there is none. */
  public Optional<byte[]> get(String objectKey) {
    return store.get(objectKey).map(object -> open(objectKey, object));
  }

  /** Deletes the object. A failure is logged, never thrown (spec #128). */
  public void delete(String objectKey) {
    try {
      deleteOrFail(objectKey);
    } catch (RuntimeException e) {
      log.warn("Could not delete the file {}; it stays in the store", objectKey, e);
    }
  }

  /** Deletes the object; throws when the store fails, for a module that tries again. */
  public void deleteOrFail(String objectKey) {
    store.delete(objectKey);
  }

  /**
   * Deletes the object once the current transaction commits, if {@code unused} then holds: a
   * rejected push operation's savepoint may have undone what made the file unused.
   */
  public void deleteAfterCommit(String objectKey, BooleanSupplier unused) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            if (unused.getAsBoolean()) {
              delete(objectKey);
            }
          }
        });
  }

  private byte[] open(String objectKey, byte[] object) {
    try {
      Cipher cipher = Cipher.getInstance(CIPHER);
      cipher.init(
          Cipher.DECRYPT_MODE,
          key,
          new GCMParameterSpec(TAG_BITS, Arrays.copyOf(object, NONCE_BYTES)));
      cipher.updateAAD(objectKey.getBytes(StandardCharsets.UTF_8));
      return cipher.doFinal(object, NONCE_BYTES, object.length - NONCE_BYTES);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Could not decrypt the file " + objectKey, e);
    }
  }
}
