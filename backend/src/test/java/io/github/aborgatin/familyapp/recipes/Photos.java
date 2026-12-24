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
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Made-up pictures for the tests of covers and Links' pictures, as files, and what is seen in a
 * file.
 */
public final class Photos {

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

  public static byte[] jpeg(int width, int height) {
    return encoded(quarters(width, height, BufferedImage.TYPE_INT_RGB), "jpeg");
  }

  /** A progressive JPEG as programs write them, in about ten scans. */
  static byte[] progressive(int width, int height) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
    try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
      ImageWriteParam param = writer.getDefaultWriteParam();
      param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
      writer.setOutput(out);
      BufferedImage image = quarters(width, height, BufferedImage.TYPE_INT_RGB);
      writer.write(null, new IIOImage(image, null, null), param);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    } finally {
      writer.dispose();
    }
    return bytes.toByteArray();
  }

  /** The two bytes that start a JPEG's scan, over and over. */
  static byte[] startsOfScans(int times) {
    ByteBuffer bytes = ByteBuffer.allocate(2 * times);
    for (int i = 0; i < times; i++) {
      bytes.putShort((short) 0xFFDA);
    }
    return bytes.array();
  }

  /** A photo with as much detail as there can be, so the hardest to make small. */
  public static byte[] noise(int width, int height) {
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
    byte[] chunk = chunk(type, content);
    return ByteBuffer.allocate(png.length + chunk.length)
        .put(png, 0, after)
        .put(chunk)
        .put(png, after, png.length - after)
        .array();
  }

  private static byte[] chunk(String type, byte[] content) {
    byte[] name = type.getBytes(StandardCharsets.US_ASCII);
    CRC32 crc = new CRC32();
    crc.update(name);
    crc.update(content);
    return ByteBuffer.allocate(12 + content.length)
        .putInt(content.length)
        .put(name)
        .put(content)
        .putInt((int) crc.getValue())
        .array();
  }

  /** A PNG of one colour, 16 bits for each of four channels: a large picture in a small file. */
  public static byte[] plainPng(int width, int height) {
    ByteArrayOutputStream pixels = new ByteArrayOutputStream();
    try (DeflaterOutputStream rows = new DeflaterOutputStream(pixels)) {
      byte[] row = new byte[1 + 8 * width];
      for (int y = 0; y < height; y++) {
        rows.write(row);
      }
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
    byte[] header =
        ByteBuffer.allocate(13)
            .putInt(width)
            .putInt(height)
            .put(new byte[] {16, 6, 0, 0, 0})
            .array();
    ByteArrayOutputStream png = new ByteArrayOutputStream();
    png.writeBytes(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
    png.writeBytes(chunk("IHDR", header));
    png.writeBytes(chunk("IDAT", pixels.toByteArray()));
    png.writeBytes(chunk("IEND", new byte[0]));
    return png.toByteArray();
  }

  /**
   * A grey progressive JPEG drawn over and over: each scan is ten bytes in the file, and takes the
   * reader a pass over the whole picture.
   */
  public static byte[] jpegOfScans(int width, int height, int scans) {
    ByteBuffer file = ByteBuffer.allocate(200 + 10 * scans);
    file.putShort((short) 0xFFD8);
    file.putShort((short) 0xFFDB).putShort((short) 67).put((byte) 0);
    for (int i = 0; i < 64; i++) {
      file.put((byte) 1);
    }
    file.putShort((short) 0xFFC2).putShort((short) 11).put((byte) 8);
    file.putShort((short) height).putShort((short) width).put(new byte[] {1, 1, 0x11, 0});
    // A code for each table, one bit long: no difference, and "nothing in the next 16,384 blocks".
    for (int[] table : new int[][] {{0x00, 0x00}, {0x10, 0xE0}}) {
      file.putShort((short) 0xFFC4).putShort((short) 20).put((byte) table[0]).put((byte) 1);
      file.put(new byte[15]).put((byte) table[1]);
    }
    for (int scan = 0; scan < scans; scan++) {
      file.putShort((short) 0xFFDA).putShort((short) 8).put(new byte[] {1, 1, 0});
      file.put(scan == 0 ? new byte[] {0, 0, 0} : new byte[] {1, 63, 0});
    }
    file.putShort((short) 0xFFD9);
    return Arrays.copyOf(file.array(), file.position());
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

  /** The JPEG with one more segment, right after its JFIF one. */
  static byte[] withSegment(byte[] jpeg, int marker, byte[] content) {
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

  public static BufferedImage read(byte[] file) {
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
