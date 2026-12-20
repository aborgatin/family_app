package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.medical.MedicalCards;
import io.modelcontextprotocol.spec.McpSchema;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;

/**
 * A Document's content as an Assistant reads it ({@code get_document}, spec #167 "Tools" Medical
 * read): a JPEG or PNG photo as an image; a PDF page by page, a page with a text layer as its text
 * and a page without one (a scan) as an image rendered with PDFBox. A call gives the whole text
 * layer, at most {@link #MAX_TEXT} characters of it, and at most {@link #MAX_PAGES} scanned pages;
 * the pages left out are listed ({@code truncated}, {@code notShown}) for a call with {@code
 * pages}. Images are at most {@link #LONG_EDGE} pixels on their long edge, the size Claude reads
 * without downscaling. A HEIC photo has no content here: neither Java nor the Assistants read it.
 */
final class DocumentContents {

  /** Scanned pages (images) a call returns at most. */
  static final int MAX_PAGES = 10;

  /**
   * Characters of text a call returns at most: about 25,000 tokens, a long lab report or discharge
   * summary whole.
   */
  static final int MAX_TEXT = 100_000;

  /** The long edge of an image, in pixels. */
  static final int LONG_EDGE = 1500;

  /** Letters and digits a page needs to count as text, not a scan. */
  private static final int TEXT_PAGE = 20;

  /** Renders at a time over the whole server: a page image is ~10 MB while it is drawn. */
  private static final Semaphore renders = new Semaphore(2);

  private static final String PDF = "application/pdf";
  private static final String JPEG = "image/jpeg";
  private static final String PNG = "image/png";

  private DocumentContents() {}

  /**
   * What the Document's content adds to its JSON (how it is shown, and for a PDF {@code pageCount}
   * and {@code pages}; a {@code note}), and the image or text parts themselves.
   */
  record Read(Map<String, Object> about, List<McpSchema.Content> contents) {}

  /** The file's content: {@code wanted} pages of a PDF, or all of them when {@code null}. */
  static Read of(MedicalCards.DocumentFile file, @Nullable List<Integer> wanted) {
    String contentType = file.document().contentType();
    return switch (contentType) {
      case PDF -> pdf(file.document().id(), file.bytes(), wanted);
      case JPEG, PNG -> photo(file.bytes(), contentType);
      default ->
          new Read(
              Map.of(
                  "content",
                  "none",
                  "note",
                  "A HEIC photo can't be shown to an Assistant; the Member can open it in the app"
                      + " (url)."),
              List.of());
    };
  }

  private static Read photo(byte[] file, String contentType) {
    BufferedImage image = read(file);
    McpSchema.Content content =
        image == null || longEdge(image) <= LONG_EDGE
            ? image(file, contentType)
            : image(encode(scaled(image), "jpeg"), JPEG);
    return new Read(Map.of("content", "image"), List.of(content));
  }

  private static Read pdf(UUID documentId, byte[] file, @Nullable List<Integer> wanted) {
    try (PDDocument pdf = Loader.loadPDF(file)) {
      int count = pdf.getNumberOfPages();
      List<Integer> pages =
          wanted != null ? wanted : IntStream.rangeClosed(1, count).boxed().toList();
      if (pages.stream().anyMatch(page -> page > count)) {
        throw ToolArguments.failed("pages", FieldErrors.VALUE_INVALID, Map.of("pageCount", count));
      }
      List<McpSchema.Content> contents = new ArrayList<>();
      List<Map<String, Object>> shown = new ArrayList<>();
      List<Integer> notShown = new ArrayList<>();
      int images = 0;
      int characters = 0;
      PDFTextStripper stripper = new PDFTextStripper();
      stripper.setSortByPosition(true);
      PDFRenderer renderer = new PDFRenderer(pdf);
      renderer.setSubsamplingAllowed(true);
      for (int page : pages) {
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        String text = stripper.getText(pdf).strip();
        boolean hasText = text.codePoints().filter(Character::isLetterOrDigit).count() >= TEXT_PAGE;
        String part = "Page " + page + ":\n" + text;
        if (hasText && characters + part.length() > MAX_TEXT && !contents.isEmpty()) {
          notShown.add(page);
          continue;
        }
        if (!hasText && images == MAX_PAGES) {
          notShown.add(page);
          continue;
        }
        if (hasText) {
          boolean cut = part.length() > MAX_TEXT; // one page alone over the cap
          String given = cut ? part.substring(0, MAX_TEXT) : part;
          characters += given.length();
          contents.add(new McpSchema.TextContent(given));
          shown.add(cut ? Map.of("page", page, "as", "text", "cut", true) : textPage(page));
        } else {
          images++;
          contents.add(image(encode(render(renderer, pdf, page), "jpeg"), JPEG));
          shown.add(Map.of("page", page, "as", "image"));
        }
      }
      boolean truncated =
          !notShown.isEmpty() || shown.stream().anyMatch(page -> page.containsKey("cut"));
      Map<String, Object> about = new LinkedHashMap<>();
      about.put("content", "pages");
      about.put("pageCount", count);
      about.put("pages", shown);
      about.put("truncated", truncated);
      if (truncated) {
        about.put("notShown", notShown);
        about.put(
            "note",
            "A call gives at most "
                + MAX_TEXT
                + " characters of text and "
                + MAX_PAGES
                + " scanned pages (images): ask for the pages in notShown with pages.");
      }
      return new Read(about, contents);
    } catch (IOException e) { // A broken PDF, or one with a password (InvalidPasswordException).
      throw new ApiException(
          HttpStatus.UNPROCESSABLE_ENTITY,
          ToolErrors.DOCUMENT_UNREADABLE,
          Map.of("documentId", documentId.toString()));
    }
  }

  private static Map<String, Object> textPage(int page) {
    return Map.of("page", page, "as", "text");
  }

  private static BufferedImage render(PDFRenderer renderer, PDDocument pdf, int page)
      throws IOException {
    PDRectangle box = pdf.getPage(page - 1).getCropBox();
    float scale = LONG_EDGE / Math.max(box.getWidth(), box.getHeight());
    renders.acquireUninterruptibly();
    try {
      return renderer.renderImage(page - 1, scale, ImageType.RGB);
    } finally {
      renders.release();
    }
  }

  @Nullable
  private static BufferedImage read(byte[] file) {
    try {
      return ImageIO.read(new ByteArrayInputStream(file));
    } catch (IOException e) {
      return null;
    }
  }

  private static int longEdge(BufferedImage image) {
    return Math.max(image.getWidth(), image.getHeight());
  }

  private static BufferedImage scaled(BufferedImage image) {
    double factor = (double) LONG_EDGE / longEdge(image);
    int width = Math.max(1, (int) Math.round(image.getWidth() * factor));
    int height = Math.max(1, (int) Math.round(image.getHeight() * factor));
    BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = scaled.createGraphics();
    try {
      graphics.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      graphics.drawImage(image, 0, 0, width, height, null);
    } finally {
      graphics.dispose();
    }
    return scaled;
  }

  private static byte[] encode(BufferedImage image, String format) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try {
      ImageIO.write(image, format, out);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out.toByteArray();
  }

  private static McpSchema.ImageContent image(byte[] bytes, String mimeType) {
    return new McpSchema.ImageContent(null, Base64.getEncoder().encodeToString(bytes), mimeType);
  }
}
