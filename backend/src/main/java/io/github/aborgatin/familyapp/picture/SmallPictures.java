package io.github.aborgatin.familyapp.picture;

import com.drew.imaging.FileType;
import com.drew.imaging.FileTypeDetector;
import com.drew.imaging.ImageProcessingException;
import com.drew.imaging.jpeg.JpegMetadataReader;
import com.drew.imaging.png.PngChunk;
import com.drew.imaging.png.PngChunkReader;
import com.drew.imaging.png.PngChunkType;
import com.drew.lang.ByteArrayReader;
import com.drew.lang.SequentialByteArrayReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.ExifReader;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Semaphore;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Makes small pictures out of files anybody could have sent: a JPEG of at most {@code maxBytes},
 * the right way up. Drawn anew, so nothing of the file but its pixels is in it: no EXIF, no
 * location. Everything stays in memory, never in a temporary file.
 *
 * <p>One maker reads one picture at a time, whoever asks; two makers don't wait for each other.
 */
public final class SmallPictures {

  /** What ImageIO reads that a file may be, as it names the formats. */
  private static final Set<String> FORMATS = Set.of("jpeg", "png");

  /** The second bytes of a JPEG's markers, after 0xFF. */
  private static final int END_OF_IMAGE = 0xD9;

  private static final int START_OF_SCAN = 0xDA;

  /**
   * What a file may be, checked before it is decoded: a small file can claim far more than the
   * memory holds, or keep the reader busy for as long as it likes.
   *
   * @param pixels the most pixels in all
   * @param side the most pixels in a row or a column: a PNG is read by whole rows
   * @param scans the most times a JPEG may be drawn over: each takes a pass over all of it
   */
  public record Limits(long pixels, int side, int scans) {

    private boolean allow(int width, int height) {
      return (long) width * height <= pixels && Math.max(width, height) <= side;
    }

    /**
     * How many scans the reader would meet in a JPEG. Not the bytes that look like one's start in a
     * segment (a thumbnail in the metadata) or after the picture (a phone's "motion photo" has a
     * video there). Whatever the reader could go on from in a broken file is looked through too.
     */
    private static int scansOf(byte[] jpeg) {
      int scans = 0;
      int at = 0;
      while (at < jpeg.length - 1) {
        int marker = jpeg[at + 1] & 0xFF;
        if (jpeg[at] != (byte) 0xFF || marker == 0xFF) {
          at++;
          continue;
        }
        at += 2;
        // Tables alone, with an end of their own, may come before the picture.
        if (marker == END_OF_IMAGE && scans > 0) {
          break;
        }
        if (marker == START_OF_SCAN) {
          scans++;
        }
        if (hasLength(marker) && at < jpeg.length - 1) {
          at += Math.max(2, (jpeg[at] & 0xFF) << 8 | (jpeg[at + 1] & 0xFF));
        }
      }
      return scans;
    }

    /**
     * Whether the reader skips a segment of the length that follows the marker: tables and frames,
     * a scan's header, the metadata and a comment. After any other it goes on right behind the
     * marker, also after one no picture has (production's reader only warns of it), so a length
     * there could hide scans.
     */
    private static boolean hasLength(int marker) {
      return (marker >= 0xC0 && marker <= 0xCF)
          || (marker >= START_OF_SCAN && marker <= 0xDD)
          || (marker >= 0xE0 && marker <= 0xEF)
          || marker == 0xFE;
    }
  }

  /** A picture made: a JPEG, and its size in pixels. */
  @SuppressWarnings("ArrayRecordComponent") // Handed over once, never compared.
  public record Picture(byte[] jpeg, int width, int height) {}

  private static final float[] QUALITIES = {0.82f, 0.65f, 0.5f};

  /** The long edge, in pixels, largest first: the next ones are for a file over the limit. */
  private final List<Integer> longEdges;

  private final int maxBytes;
  private final Limits limits;
  private final Semaphore reading = new Semaphore(1);

  /**
   * @param longEdges the long edge of the picture made, in pixels, and the smaller ones to try when
   *     it is over {@code maxBytes}
   */
  public SmallPictures(List<Integer> longEdges, int maxBytes, Limits limits) {
    this.longEdges = List.copyOf(longEdges);
    this.maxBytes = maxBytes;
    this.limits = limits;
  }

  /** The JPEG of {@link #picture}. */
  public byte[] of(byte[] file) {
    return picture(file).jpeg();
  }

  /**
   * The small picture made from the file; {@link UnusablePictureException} when it isn't a JPEG or
   * a PNG, is a broken one, or is over the limits.
   */
  public Picture picture(byte[] file) {
    reading.acquireUninterruptibly();
    try {
      return small(upright(read(file), orientation(file)));
    } finally {
      reading.release();
    }
  }

  private static UnusablePictureException unsupported() {
    return new UnusablePictureException(UnusablePictureException.Reason.UNSUPPORTED);
  }

  /** The picture, at most the first of {@link #longEdges} on its long edge, on white, in sRGB. */
  private BufferedImage read(byte[] file) {
    try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
      Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
      if (!readers.hasNext()) {
        throw unsupported();
      }
      ImageReader reader = readers.next();
      try {
        String format = reader.getFormatName().toLowerCase(Locale.ROOT);
        if (!FORMATS.contains(format)) {
          throw unsupported();
        }
        reader.setInput(in, true, true);
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        if (!limits.allow(width, height)
            || (format.equals("jpeg") && Limits.scansOf(file) > limits.scans())) {
          throw new UnusablePictureException(UnusablePictureException.Reason.TOO_LARGE);
        }
        // Every nth pixel of a large photo, still twice what is needed: a fraction of the memory.
        int step = Math.max(1, Math.max(width, height) / (2 * longEdges.get(0)));
        ImageReadParam param = reader.getDefaultReadParam();
        param.setSourceSubsampling(step, step, 0, 0);
        return fitted(reader.read(0, param), longEdges.get(0));
      } finally {
        reader.dispose();
      }
    } catch (UnusablePictureException e) {
      throw e;
    } catch (IOException | RuntimeException e) { // ImageIO throws anything on a broken file.
      throw unsupported();
    }
  }

  /**
   * How the camera was held, as EXIF numbers it; 1, upright, when the file doesn't say. Reads EXIF
   * alone: a PNG's compressed texts, unpacked, could fill the memory.
   */
  private static int orientation(byte[] file) {
    try {
      Metadata metadata = new Metadata();
      ExifReader reader = new ExifReader();
      if (FileTypeDetector.detectFileType(new ByteArrayInputStream(file)) == FileType.Jpeg) {
        JpegMetadataReader.process(metadata, new ByteArrayInputStream(file), List.of(reader));
      } else {
        for (PngChunk chunk :
            new PngChunkReader()
                .extract(new SequentialByteArrayReader(file), Set.of(PngChunkType.eXIf))) {
          reader.extract(new ByteArrayReader(chunk.getBytes()), metadata);
        }
      }
      ExifIFD0Directory exif = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
      Integer orientation =
          exif == null ? null : exif.getInteger(ExifIFD0Directory.TAG_ORIENTATION);
      return orientation == null ? 1 : orientation;
    } catch (ImageProcessingException | IOException e) {
      return 1;
    }
  }

  private static BufferedImage upright(BufferedImage image, int orientation) {
    int w = image.getWidth();
    int h = image.getHeight();
    // Where a point (x, y) goes: x' = m00 x + m01 y + m02, y' = m10 x + m11 y + m12.
    AffineTransform turn =
        switch (orientation) {
          case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
          case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
          case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
          case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
          case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
          case 7 -> new AffineTransform(0, -1, -1, 0, h, w);
          case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);
          default -> null;
        };
    if (turn == null) {
      return image;
    }
    boolean onItsSide = orientation >= 5;
    BufferedImage upright =
        new BufferedImage(onItsSide ? h : w, onItsSide ? w : h, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = upright.createGraphics();
    graphics.drawImage(image, turn, null);
    graphics.dispose();
    return upright;
  }

  /** The first encoding that is small enough: worse, then smaller; the last one always is. */
  private Picture small(BufferedImage image) {
    Picture made = new Picture(new byte[0], 0, 0);
    for (int edge : longEdges) {
      BufferedImage fitted = fitted(image, edge);
      for (float quality : QUALITIES) {
        made = new Picture(jpeg(fitted, quality), fitted.getWidth(), fitted.getHeight());
        if (made.jpeg().length <= maxBytes) {
          return made;
        }
      }
    }
    return made;
  }

  /** The picture on white, no longer than {@code edge}: halved until near, so none is skipped. */
  private static BufferedImage fitted(BufferedImage image, int edge) {
    double factor = Math.min(1, (double) edge / Math.max(image.getWidth(), image.getHeight()));
    int width = Math.max(1, (int) Math.round(image.getWidth() * factor));
    int height = Math.max(1, (int) Math.round(image.getHeight() * factor));
    BufferedImage near = image;
    while (near.getWidth() > 2 * width && near.getHeight() > 2 * height) {
      near = drawn(near, near.getWidth() / 2, near.getHeight() / 2);
    }
    return drawn(near, width, height);
  }

  private static BufferedImage drawn(BufferedImage image, int width, int height) {
    BufferedImage drawn = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = drawn.createGraphics();
    graphics.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    graphics.drawImage(image, 0, 0, width, height, Color.WHITE, null);
    graphics.dispose();
    return drawn;
  }

  private static byte[] jpeg(BufferedImage image, float quality) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
    try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
      ImageWriteParam param = writer.getDefaultWriteParam();
      param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      param.setCompressionQuality(quality);
      writer.setOutput(out);
      writer.write(null, new IIOImage(image, null, null), param);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } finally {
      writer.dispose();
    }
    return bytes.toByteArray();
  }
}
