package io.github.aborgatin.familyapp.mcp.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 * and a page without one (a scan) as an image rendered with PDFBox, at most {@link #MAX_PAGES}
 * pages a call. Images are at most {@link #LONG_EDGE} pixels on their long edge, the size Claude
 * reads without downscaling. A HEIC photo has no content here: neither Java nor the Assistants read
 * it.
 */
final class DocumentContents {

  /** Pages a call returns at most. */
  static final int MAX_PAGES = 10;

  /** The long edge of an image, in pixels. */
  static final int LONG_EDGE = 1500;

  /** Letters and digits a page needs to count as text, not a scan. */
  private static final int TEXT_PAGE = 20;

  /** Renders at a time over the whole server: a page image is ~10 MB while it is drawn. */
  private static final Semaphore renders = new Semaphore(2);

  private static final String JPEG = "image/jpeg";

  private static final ObjectMapper json = new ObjectMapper();

  private DocumentContents() {}

  /** What a photo or a PDF's pages hold, after {@code head} (the Document's JSON). */
  static List<McpSchema.Content> of(
      String type, byte[] file, Optional<List<Integer>> pages, Map<String, Object> head) {
    return switch (type) {
      case "pdf" -> pdf(file, pages, head);
      case "jpeg", "png" -> photo(file, type, head);
      default -> {
        head.put("content", "none");
        head.put(
            "note",
            "A HEIC photo can't be shown to an Assistant; the Member can open it in the app (url).");
        yield List.of(json(head));
      }
    };
  }

  private static List<McpSchema.Content> photo(byte[] file, String type, Map<String, Object> head) {
    head.put("content", "image");
    BufferedImage image = read(file);
    McpSchema.Content content =
        image == null || longEdge(image) <= LONG_EDGE
            ? image(file, "image/" + type)
            : image(encode(scaled(image), "jpeg"), JPEG);
    return List.of(json(head), content);
  }

  private static List<McpSchema.Content> pdf(
      byte[] file, Optional<List<Integer>> wanted, Map<String, Object> head) {
    try (PDDocument pdf = Loader.loadPDF(file)) {
      int count = pdf.getNumberOfPages();
      List<Integer> pages =
          wanted.orElseGet(
              () -> IntStream.rangeClosed(1, Math.min(count, MAX_PAGES)).boxed().toList());
      if (pages.stream().anyMatch(page -> page > count)) {
        throw new ApiException(
            HttpStatus.BAD_REQUEST,
            "validation.failed",
            Map.of(
                "errors",
                List.of(Map.of("field", "pages", "code", FieldErrors.VALUE_INVALID)),
                "pageCount",
                count));
      }
      List<McpSchema.Content> contents = new ArrayList<>();
      List<Map<String, Object>> shown = new ArrayList<>();
      PDFTextStripper stripper = new PDFTextStripper();
      stripper.setSortByPosition(true);
      PDFRenderer renderer = new PDFRenderer(pdf);
      renderer.setSubsamplingAllowed(true);
      for (int page : pages) {
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        String text = stripper.getText(pdf).strip();
        boolean hasText = text.codePoints().filter(Character::isLetterOrDigit).count() >= TEXT_PAGE;
        shown.add(Map.of("page", page, "as", hasText ? "text" : "image"));
        contents.add(
            hasText
                ? new McpSchema.TextContent("Page " + page + ":\n" + text)
                : image(encode(render(renderer, pdf, page), "jpeg"), JPEG));
      }
      head.put("content", "pages");
      head.put("pageCount", count);
      head.put("pages", shown);
      if (wanted.isEmpty() && count > MAX_PAGES) {
        head.put(
            "note",
            "Only the first "
                + MAX_PAGES
                + " pages; ask for others with pages (at most "
                + MAX_PAGES
                + " a call).");
      }
      contents.add(0, json(head));
      return contents;
    } catch (IOException e) { // A broken PDF, or one with a password (InvalidPasswordException).
      throw unreadable(head);
    }
  }

  private static ApiException unreadable(Map<String, Object> head) {
    return new ApiException(
        HttpStatus.UNPROCESSABLE_ENTITY,
        ToolErrors.DOCUMENT_UNREADABLE,
        Map.of("documentId", String.valueOf(head.get("id"))));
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

  private static McpSchema.TextContent json(Map<String, Object> head) {
    try {
      return new McpSchema.TextContent(json.writeValueAsString(head));
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
