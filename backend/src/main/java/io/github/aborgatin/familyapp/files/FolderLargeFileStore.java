package io.github.aborgatin.familyapp.files;

import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * The large files of local development ({@code VIDEOS_FOLDER}): each object a file in a folder, as
 * in {@link FolderFileStore}, moved into place once whole.
 */
final class FolderLargeFileStore implements LargeFileStore {

  private final FolderFileStore folder;

  FolderLargeFileStore(Path folder) {
    this.folder = new FolderFileStore(folder);
  }

  @Override
  public Writing write(String key) {
    Path target = folder.pathOf(key);
    try {
      Files.createDirectories(target.getParent());
      Path partial = Files.createTempFile(target.getParent(), ".partial-", "");
      return new PartialFile(partial, target, Files.newOutputStream(partial));
    } catch (IOException e) {
      throw new UncheckedIOException("Could not store " + key, e);
    }
  }

  @Override
  public Optional<byte[]> read(String key, long from, int length) {
    Path path = folder.pathOf(key);
    if (!Files.isRegularFile(path)) {
      return Optional.empty();
    }
    try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
      byte[] bytes = new byte[(int) Math.max(0, Math.min(length, file.length() - from))];
      file.seek(from);
      file.readFully(bytes);
      return Optional.of(bytes);
    } catch (IOException e) {
      throw new UncheckedIOException("Could not read " + key, e);
    }
  }

  @Override
  public void delete(String key) {
    folder.delete(key);
  }

  private static final class PartialFile implements Writing {

    private final Path partial;
    private final Path target;
    private final OutputStream out;

    PartialFile(Path partial, Path target, OutputStream out) {
      this.partial = partial;
      this.target = target;
      this.out = out;
    }

    @Override
    public void write(byte[] bytes) {
      try {
        out.write(bytes);
      } catch (IOException e) {
        throw new UncheckedIOException("Could not store " + target, e);
      }
    }

    @Override
    public void finish() {
      try {
        out.close();
        Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException e) {
        throw new UncheckedIOException("Could not store " + target, e);
      }
    }

    @Override
    public void close() {
      try {
        out.close();
        Files.deleteIfExists(partial);
      } catch (IOException e) {
        throw new UncheckedIOException("Could not clean up " + partial, e);
      }
    }
  }
}
