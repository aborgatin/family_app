package io.github.aborgatin.familyapp.recipes;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import javax.imageio.ImageIO;

/** Made-up pictures for the cover tests, as files, and what is seen in a file. */
final class Photos {

  private Photos() {}

  /** Four coloured quarters: red, green over blue, white. */
  static BufferedImage quarters(int width, int height, int type) {
    BufferedImage image = new BufferedImage(width, height, type);
    Graphics2D graphics = image.createGraphics();
    int x = width / 2;
    int y = height / 2;
    graphics.setColor(Color.RED);
    graphics.fillRect(0, 0, x, y);
    graphics.setColor(Color.GREEN);
    graphics.fillRect(x, 0, width - x, y);
    graphics.setColor(Color.BLUE);
    graphics.fillRect(0, y, x, height - y);
    graphics.setColor(Color.WHITE);
    graphics.fillRect(x, y, width - x, height - y);
    graphics.dispose();
    return image;
  }

  static byte[] jpeg(int width, int height) {
    return encoded(quarters(width, height, BufferedImage.TYPE_INT_RGB), "jpeg");
  }

  /** A photo with as much detail as there can be, so the hardest to make small. */
  static byte[] noise(int width, int height) {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Random random = new Random(1);
    for (int x = 0; x < width; x++) {
      for (int y = 0; y < height; y++) {
        image.setRGB(x, y, random.nextInt());
      }
    }
    return encoded(image, "jpeg");
  }

  static byte[] encoded(BufferedImage image, String format) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try {
      if (!ImageIO.write(image, format, out)) {
        throw new IllegalStateException("No writer of " + format);
      }
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
    return out.toByteArray();
  }

  /** The JPEG with an EXIF segment: how the camera was held, and where the photo was taken. */
  static byte[] withExif(byte[] jpeg, int orientation, String place) {
    byte[] start = "Exif\0\0".getBytes(StandardCharsets.US_ASCII);
    byte[] exif = exif(orientation, place);
    return withSegment(
        jpeg, 0xE1, ByteBuffer.allocate(6 + exif.length).put(start).put(exif).array());
  }

  /** What an EXIF segment of a JPEG, or an {@code eXIf} chunk of a PNG, holds. */
  static byte[] exif(int orientation, String place) {
    byte[] text = place.getBytes(StandardCharsets.US_ASCII);
    ByteBuffer exif = ByteBuffer.allocate(8 + 2 + 2 * 12 + 4 + text.length + 1);
    exif.put("MM".getBytes(StandardCharsets.US_ASCII)).putShort((short) 42).putInt(8);
    exif.putShort((short) 2);
    // ImageDescription, a text after the directory; then Orientation, one short.
    exif.putShort((short) 0x010E).putShort((short) 2).putInt(text.length + 1).putInt(8 + 2 + 28);
    exif.putShort((short) 0x0112).putShort((short) 3).putInt(1);
    exif.putShort((short) orientation).putShort((short) 0);
    exif.putInt(0).put(text);
    return exif.array();
  }

  /** The PNG with one more chunk, right after its header. */
  static byte[] withChunk(byte[] png, String type, byte[] content) {
    int after = 8 + 4 + 4 + 13 + 4;
    byte[] name = type.getBytes(StandardCharsets.US_ASCII);
    CRC32 crc = new CRC32();
    crc.update(name);
    crc.update(content);
    return ByteBuffer.allocate(png.length + 12 + content.length)
        .put(png, 0, after)
        .putInt(content.length)
        .put(name)
        .put(content)
        .putInt((int) crc.getValue())
        .put(png, after, png.length - after)
        .array();
  }

  /** A compressed text ({@code zTXt}) of 1 GB of zeros, about 1 MB as it is in the file. */
  static byte[] enormousText() {
    ByteArrayOutputStream chunk = new ByteArrayOutputStream();
    chunk.writeBytes("Comment\0\0".getBytes(StandardCharsets.US_ASCII));
    byte[] zeros = new byte[1024 * 1024];
    try (DeflaterOutputStream text = new DeflaterOutputStream(chunk)) {
      for (int megabytes = 0; megabytes < 1024; megabytes++) {
        text.write(zeros);
      }
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
    return chunk.toByteArray();
  }

  /** The JPEG with this colour profile (ICC). */
  static byte[] withProfile(byte[] jpeg, byte[] profile) {
    byte[] start = "ICC_PROFILE\0\u0001\u0001".getBytes(StandardCharsets.US_ASCII);
    byte[] segment = Arrays.copyOf(start, start.length + profile.length);
    System.arraycopy(profile, 0, segment, start.length, profile.length);
    return withSegment(jpeg, 0xE2, segment);
  }

  /** The JPEG with one more segment, right after its JFIF one. */
  private static byte[] withSegment(byte[] jpeg, int marker, byte[] content) {
    int after = 4 + ByteBuffer.wrap(jpeg).getShort(4);
    return ByteBuffer.allocate(jpeg.length + 4 + content.length)
        .put(jpeg, 0, after)
        .put((byte) 0xFF)
        .put((byte) marker)
        .putShort((short) (content.length + 2))
        .put(content)
        .put(jpeg, after, jpeg.length - after)
        .array();
  }

  static BufferedImage read(byte[] file) {
    try {
      return ImageIO.read(new ByteArrayInputStream(file));
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The colours in the middle of the four quarters, as a reader names them, row by row. */
  static List<String> quartersOf(BufferedImage image) {
    int x = image.getWidth() / 4;
    int y = image.getHeight() / 4;
    return List.of(
        named(image.getRGB(x, y)),
        named(image.getRGB(3 * x, y)),
        named(image.getRGB(x, 3 * y)),
        named(image.getRGB(3 * x, 3 * y)));
  }

  private static String named(int rgb) {
    Color color = new Color(rgb);
    boolean red = color.getRed() > 200;
    boolean green = color.getGreen() > 200;
    boolean blue = color.getBlue() > 200;
    return red && green && blue
        ? "white"
        : red && !green && !blue
            ? "red"
            : green && !red && !blue ? "green" : blue && !red && !green ? "blue" : color.toString();
  }
}
