package io.github.aborgatin.familyapp.links.video;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import jakarta.servlet.http.HttpServletRequest;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.apache.tomcat.util.http.fileupload.FileItemIterator;
import org.apache.tomcat.util.http.fileupload.FileItemStream;
import org.apache.tomcat.util.http.fileupload.FileUpload;
import org.apache.tomcat.util.http.fileupload.servlet.ServletRequestContext;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;

/**
 * The {@code multipart/form-data} of a video's upload, read as it arrives: text fields and one
 * {@code file}, no second one. Spring's own reading holds a whole file in memory (and stops at the
 * Documents' 20 MB), so this uses the streaming reader of the Tomcat the app runs in, and nothing
 * here may ask the request for its parameters or parts, which would read it that way.
 */
public final class VideoForm {

  /** A note of 4000 characters, in UTF-8, and room to spare. */
  private static final int MAX_FIELD_BYTES = 64 * 1024;

  private static final int MAX_FIELDS = 20;

  /** What the request may have besides the file. */
  private static final long OTHER_BYTES = 1024 * 1024;

  private final FileItemIterator parts;
  private final Map<String, String> fields = new HashMap<>();
  private final InputStream file;
  private int fieldsRead;
  private boolean restRead;

  private VideoForm(FileItemIterator parts) throws IOException {
    this.parts = parts;
    InputStream found = readFieldsUpToFile();
    if (found == null) {
      new FieldErrors().add("file", FieldErrors.REQUIRED).throwIfAny();
    }
    this.file = Objects.requireNonNull(found);
  }

  /** What is done with an upload's form; its file must be read to the end, or refused. */
  @FunctionalInterface
  public interface Use {
    void of(VideoForm form) throws IOException;
  }

  /**
   * Reads the request's form as far as its file and gives it to {@code use}. A body that says it is
   * larger than a video may be is {@code link.video_too_large} before it is read. After any other
   * refusal the rest of the file is read and thrown away, up to the same size: a client that is
   * still sending would see a broken connection instead of the answer. A request that breaks off is
   * {@code request.invalid}, for nobody to see.
   */
  public static void read(HttpServletRequest request, long maxBytes, Use use) {
    if (request.getContentLengthLong() > maxBytes + OTHER_BYTES) {
      throw CheckedVideo.tooLarge(maxBytes);
    }
    try {
      VideoForm form =
          new VideoForm(new FileUpload().getItemIterator(new ServletRequestContext(request)));
      try {
        use.of(form);
      } catch (ApiException refused) {
        if (refused.status() != HttpStatus.PAYLOAD_TOO_LARGE) {
          drain(request.getInputStream(), maxBytes);
        }
        throw refused;
      }
    } catch (IOException e) {
      throw invalid();
    }
  }

  private static ApiException invalid() {
    return new ApiException(HttpStatus.BAD_REQUEST, "request.invalid");
  }

  /** The field's text, or {@code null}; those sent after the file only once that is read. */
  @Nullable
  public String field(String name) {
    return fields.get(name);
  }

  /** The file; at its end, the fields that follow it are read too. */
  public InputStream file() {
    return new FilterInputStream(file) {
      @Override
      public int read() throws IOException {
        int read = super.read();
        if (read < 0) {
          readRest();
        }
        return read;
      }

      @Override
      public int read(byte[] into, int offset, int length) throws IOException {
        int read = super.read(into, offset, length);
        if (read < 0) {
          readRest();
        }
        return read;
      }
    };
  }

  private void readRest() throws IOException {
    if (!restRead) {
      restRead = true;
      if (readFieldsUpToFile() != null) {
        throw invalid(); // Reading a second file through could take for ever.
      }
    }
  }

  @Nullable
  private InputStream readFieldsUpToFile() throws IOException {
    while (parts.hasNext()) {
      FileItemStream part = parts.next();
      if ("file".equals(part.getFieldName())) {
        return part.openStream();
      }
      byte[] text = part.openStream().readNBytes(MAX_FIELD_BYTES + 1);
      fieldsRead++;
      if (text.length > MAX_FIELD_BYTES || fieldsRead > MAX_FIELDS) {
        throw invalid();
      }
      fields.put(part.getFieldName(), new String(text, StandardCharsets.UTF_8));
    }
    return null;
  }

  private static void drain(InputStream body, long maxBytes) throws IOException {
    byte[] buffer = new byte[64 * 1024];
    long left = maxBytes;
    while (left > 0) {
      int read = body.read(buffer);
      if (read < 0) {
        return;
      }
      left -= read;
    }
  }
}
