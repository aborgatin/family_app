package io.github.aborgatin.familyapp.recipes;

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
import io.github.aborgatin.familyapp.error.ApiException;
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
import org.springframework.http.HttpStatus;

/**
 * A cover as it is stored, made from the picture a Member uploads (ADR-0016): a JPEG of at most
 * {@link #MAX_BYTES}, the right way up. Drawn anew, so nothing of the file but its pixels is in it:
 * no EXIF, no location. Everything stays in memory, never in a temporary file.
 */
final class CoverImage {

  /** The long edge, in pixels: sharp across a phone's screen. The next ones are for a file over. */
  private static final int[] LONG_EDGES = {1280, 960, 640};

  private static final float[] QUALITIES = {0.82f, 0.65f, 0.5f};

  static final int MAX_BYTES = 400 * 1024;

  /** Above any phone's photo (48 to 50 million); a small file can claim far more. */
  private static final long MAX_PIXELS = 60_000_000;

  /** What ImageIO reads that a Member may upload, as it names the formats. */
  private static final Set<String> FORMATS = Set.of("jpeg", "png");

  /**
   * Pictures read at a time over the whole server. Memory it takes meanwhile, measured: ~50 MB for
   * a photo of 60 megapixels (~250 MB for a progressive one, outside the heap), at worst ~450 MB,
   * for a PNG of 16 bits a colour just too small to be read by every nth pixel.
   */
  private static final Semaphore reading = new Semaphore(1);

  private CoverImage() {}

  /**
   * The cover made from the file. {@code recipe.cover_unsupported_type} (415) when it isn't a JPEG
   * or a PNG, or is a broken one; {@code recipe.cover_too_large} (413) for too many pixels.
   */
  static byte[] of(byte[] file) {
    reading.acquireUninterruptibly();
    try {
      return small(upright(read(file), orientation(file)));
    } finally {
      reading.release();
    }
  }

  static ApiException tooLarge() {
    return new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "recipe.cover_too_large");
  }

  private static ApiException unsupported() {
    return new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "recipe.cover_unsupported_type");
  }

  /** The picture, at most {@link #LONG_EDGES}' first on its long edge, on white, in sRGB. */
  private static BufferedImage read(byte[] file) {
    try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
      Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
      if (!readers.hasNext()) {
        throw unsupported();
      }
      ImageReader reader = readers.next();
      try {
        if (!FORMATS.contains(reader.getFormatName().toLowerCase(Locale.ROOT))) {
          throw unsupported();
        }
        reader.setInput(in, true, true);
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        if ((long) width * height > MAX_PIXELS) {
          throw tooLarge();
        }
        // Every nth pixel of a large photo, still twice what is needed: a fraction of the memory.
        int step = Math.max(1, Math.max(width, height) / (2 * LONG_EDGES[0]));
        ImageReadParam param = reader.getDefaultReadParam();
        param.setSourceSubsampling(step, step, 0, 0);
        return fitted(reader.read(0, param), LONG_EDGES[0]);
      } finally {
        reader.dispose();
      }
    } catch (ApiException e) {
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
  private static byte[] small(BufferedImage image) {
    byte[] encoded = {};
    for (int edge : LONG_EDGES) {
      BufferedImage fitted = fitted(image, edge);
      for (float quality : QUALITIES) {
        encoded = jpeg(fitted, quality);
        if (encoded.length <= MAX_BYTES) {
          return encoded;
        }
      }
    }
    return encoded;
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
