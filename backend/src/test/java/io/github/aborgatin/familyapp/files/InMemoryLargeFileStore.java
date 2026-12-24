package io.github.aborgatin.familyapp.files;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * The store of large files for tests: objects in a map. As {@link InMemoryFileStore}, a test sees
 * and changes what is stored, makes deletes fail, looks around while an object is being written
 * ({@link #whileWriting}, {@link #onceWhileWriting}), and sees which ranges were read ({@link
 * #reads}). Import {@link Config} and call {@link #reset} in {@code @BeforeEach}.
 */
public final class InMemoryLargeFileStore implements LargeFileStore {

  /** One range read from the store. */
  public record Read(String key, long from, int length) {}

  private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
  private final List<Read> reads = new CopyOnWriteArrayList<>();
  private volatile boolean failingDeletes;
  private volatile Runnable onWrite = () -> {};

  @Override
  public Writing write(String key) {
    ByteArrayOutputStream written = new ByteArrayOutputStream();
    return new Writing() {
      @Override
      public void write(byte[] bytes) {
        onWrite.run();
        written.writeBytes(bytes);
      }

      @Override
      public void finish() {
        objects.put(key, written.toByteArray());
      }

      @Override
      public void close() {}
    };
  }

  @Override
  public Optional<byte[]> read(String key, long from, int length) {
    reads.add(new Read(key, from, length));
    return Optional.ofNullable(objects.get(key))
        .map(
            object ->
                Arrays.copyOfRange(
                    object,
                    (int) Math.min(from, object.length),
                    (int) Math.min(from + length, object.length)));
  }

  @Override
  public void delete(String key) {
    if (failingDeletes) {
      throw new IllegalStateException("The store is unavailable (a test's failDeletes)");
    }
    objects.remove(key);
  }

  /** The stored bytes of the object, or empty when there is none. */
  public Optional<byte[]> object(String key) {
    return Optional.ofNullable(objects.get(key)).map(byte[]::clone);
  }

  /** Puts these bytes in the object's place, as somebody with the bucket's token could. */
  public void replace(String key, byte[] bytes) {
    objects.put(key, bytes.clone());
  }

  /** The keys of every whole object. */
  public Set<String> keys() {
    return Map.copyOf(objects).keySet();
  }

  /** Loses the object, as the provider could. */
  public void lose(String key) {
    objects.remove(key);
  }

  /** From now on, every delete throws, or none does. */
  public void failDeletes(boolean fail) {
    failingDeletes = fail;
  }

  /** From now on, runs {@code check} at every chunk that arrives, while the upload is open. */
  public void whileWriting(Runnable check) {
    onWrite = check;
  }

  /** Runs {@code change} once, while the next object is being written. */
  public void onceWhileWriting(Change change) {
    AtomicBoolean ran = new AtomicBoolean();
    whileWriting(
        () -> {
          if (!ran.getAndSet(true)) {
            try {
              change.run();
            } catch (Exception e) {
              throw new IllegalStateException(e);
            }
          }
        });
  }

  /** What a test does meanwhile; it may fail with any exception. */
  @FunctionalInterface
  public interface Change {
    void run() throws Exception;
  }

  /** The ranges read since the last {@link #reset} or {@link #forgetReads}. */
  public List<Read> reads() {
    return List.copyOf(reads);
  }

  public void forgetReads() {
    reads.clear();
  }

  public void reset() {
    objects.clear();
    reads.clear();
    failingDeletes = false;
    onWrite = () -> {};
  }

  /** Puts an {@code InMemoryLargeFileStore} in the context, in place of the configured store. */
  @TestConfiguration(proxyBeanMethods = false)
  public static class Config {

    @Bean
    @Primary
    InMemoryLargeFileStore inMemoryLargeFileStore() {
      return new InMemoryLargeFileStore();
    }
  }
}
