package io.github.aborgatin.familyapp.links.preview;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.Optional;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * Gets a whole page for the readers of Kept pages (spec #305), by {@link SafeFetch} as a preview's:
 * public addresses only, no login, cookies or proxy, the same limits on time and redirects. The
 * sources' pages carry their data anywhere, so more bytes are taken; and they are asked by the
 * app's own name alone, for {@code text/html}, without which Threads leaves the data out.
 */
@Component
public class PageFetch {

  /** Several times what the pages of the known sources are. */
  private static final int MAX_BYTES = 5 * 1024 * 1024;

  private static final String AGENT = "FamilyAppLinkPreview/1.0";

  private final SafeFetch fetch;

  PageFetch(SafeFetch fetch) {
    this.fetch = fetch;
  }

  /** {@code address}: where the redirects led. */
  public record FetchedPage(URI address, Document html) {}

  /** The page wasn't got, or isn't the one asked for. */
  public static final class NotReadException extends Exception {

    private static final long serialVersionUID = 1L;

    private final boolean refused;

    private NotReadException(String message, @Nullable Throwable cause, boolean refused) {
      super(message, cause);
      this.refused = refused;
    }

    /** The source answered, and not with what was asked; {@code message} names no address. */
    public static NotReadException refusal(String message) {
      return new NotReadException(message, null, true);
    }

    /** {@code false}: there was no answer, or the source failed. */
    public boolean refused() {
      return refused;
    }
  }

  /** The address as it may be asked, or empty for none that may. */
  public static Optional<URI> address(@Nullable String written) {
    return written == null ? Optional.empty() : WebAddress.of(written);
  }

  public FetchedPage get(URI address) throws NotReadException {
    SafeFetch.Fetched page;
    try {
      page = fetch.get(address, "text/html", MAX_BYTES, AGENT);
    } catch (SafeFetch.RefusedException e) {
      throw new NotReadException("refused", e, true);
    } catch (IOException e) {
      throw new NotReadException("not now", e, false);
    }
    if (!page.whole()) {
      throw NotReadException.refusal("a page too large");
    }
    return new FetchedPage(page.address(), parsed(page));
  }

  private static Document parsed(SafeFetch.Fetched page) {
    try {
      return Jsoup.parse(
          new ByteArrayInputStream(page.body()),
          SafeFetch.charset(page.contentType()),
          page.address().toString());
    } catch (IOException e) { // From memory.
      throw new UncheckedIOException(e);
    }
  }
}
