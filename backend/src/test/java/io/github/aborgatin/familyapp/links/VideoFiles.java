package io.github.aborgatin.familyapp.links;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;

/**
 * Tiny real videos, written by a Mac's own encoder ({@code src/test/resources/videos}), and the
 * form they are uploaded in. As an iPhone writes them, both have their {@code moov}, which says
 * what they are, at the end.
 */
public final class VideoFiles {

  public static final String FORM = "multipart/form-data; boundary=video-form";

  /** MP4, H.264, 10 seconds, 15 KB. */
  public static final byte[] H264 = resource("h264.mp4");

  /** MOV, HEVC, 2 seconds. */
  static final byte[] HEVC = resource("hevc.mov");

  private VideoFiles() {}

  /** {@link #H264} made larger by {@code bytes} of noise no player looks at; it still plays. */
  static byte[] h264(int bytes) {
    byte[] padding = new byte[bytes];
    new Random(bytes).nextBytes(padding);
    ByteBuffer.wrap(padding).putInt(bytes).put("free".getBytes(StandardCharsets.US_ASCII));
    int moov = indexOf(H264, "moov") - 4;
    return joined(Arrays.copyOf(H264, moov), padding, Arrays.copyOfRange(H264, moov, H264.length));
  }

  /** {@link #H264} saying it holds another codec ({@code mp4v}, {@code hev1}). */
  static byte[] ofCodec(String codec) {
    byte[] video = H264.clone();
    System.arraycopy(codec.getBytes(StandardCharsets.US_ASCII), 0, video, indexOf(H264, "avc1"), 4);
    return video;
  }

  /** The body of an upload: the text fields, then the {@code file}; {@link #FORM} is its type. */
  public static byte[] form(Map<String, String> fields, byte[] file) {
    return joined(fields(fields), filePart(file), end());
  }

  /** The fields every upload has: the Link it makes and its Folder. */
  static Map<String, String> newLink(UUID linkId, UUID folderId) {
    return Map.of("linkId", linkId.toString(), "folderId", folderId.toString());
  }

  static byte[] fields(Map<String, String> fields) {
    StringBuilder text = new StringBuilder();
    fields.forEach(
        (name, value) ->
            text.append("--video-form\r\nContent-Disposition: form-data; name=\"")
                .append(name)
                .append("\"\r\n\r\n")
                .append(value)
                .append("\r\n"));
    return text.toString().getBytes(StandardCharsets.UTF_8);
  }

  static byte[] filePart(byte[] file) {
    return joined(
        """
        --video-form\r
        Content-Disposition: form-data; name="file"; filename="IMG_0001.MOV"\r
        Content-Type: application/octet-stream\r
        \r
        """
            .getBytes(StandardCharsets.US_ASCII),
        file,
        "\r\n".getBytes(StandardCharsets.US_ASCII));
  }

  static byte[] end() {
    return "--video-form--\r\n".getBytes(StandardCharsets.US_ASCII);
  }

  static byte[] joined(byte[]... pieces) {
    ByteArrayOutputStream joined = new ByteArrayOutputStream();
    for (byte[] piece : pieces) {
      joined.writeBytes(piece);
    }
    return joined.toByteArray();
  }

  private static int indexOf(byte[] file, String type) {
    return new String(file, StandardCharsets.ISO_8859_1).indexOf(type);
  }

  private static byte[] resource(String name) {
    try (InputStream file = VideoFiles.class.getResourceAsStream("/videos/" + name)) {
      return Objects.requireNonNull(file).readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
