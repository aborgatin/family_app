package io.github.aborgatin.familyapp.links.preview;

import java.io.IOException;
import java.net.URI;
import java.util.Optional;
import org.jsoup.nodes.Document;
import org.springframework.beans.factory.annotation.Autowired;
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
  static final int MAX_BYTES = 5 * 1024 * 1024;

  private final SafeFetch.Fetcher fetcher;

  @Autowired
  PageFetch(SafeFetch fetch) {
    this(fetch::get);
  }

  /** For {@link BroughtAnswers#pages}. */
  PageFetch(SafeFetch.Fetcher fetcher) {
    this.fetcher = fetcher;
  }

  /**
   * What the site answered.
   *
   * @param address where the redirects led
   * @param isHtml whether the site calls it a page; {@code html} is of whatever it is
   */
  public record FetchedPage(URI address, boolean isHtml, Document html) {

    /** What {@code reference}, as this page writes it, names; empty for none that may be asked. */
    public Optional<URI> address(@Nullable String reference) {
      return WebAddress.of(address, reference);
    }
  }

  /** Why a page wasn't read. */
  public enum Reason {
    /** There was no answer, or the source failed. */
    NOT_NOW,
    /** The source answered, and not with what was asked. */
    REFUSED,
    /** The source says that there is no such page. */
    GONE
  }

  /** The page wasn't got, or isn't the one asked for. */
  public static final class NotReadException extends Exception {

    private static final long serialVersionUID = 1L;

    private final Reason reason;

    private NotReadException(String message, @Nullable Throwable cause, Reason reason) {
      super(message, cause);
      this.reason = reason;
    }

    /** {@link Reason#REFUSED}; {@code message} names no address. */
    public static NotReadException refusal(String message) {
      return new NotReadException(message, null, Reason.REFUSED);
    }

    public Reason reason() {
      return reason;
    }
  }

  /** The address as it may be asked, or empty for none that may. */
  public static Optional<URI> address(@Nullable String written) {
    return written == null ? Optional.empty() : WebAddress.of(written);
  }

  /** The page at the address; one that asks to log in instead is a refusal. */
  public FetchedPage get(URI address) throws NotReadException {
    SafeFetch.Fetched page;
    try {
      page = fetcher.get(address, "text/html", MAX_BYTES, SafeFetch.APP);
    } catch (SafeFetch.GoneException e) {
      throw new NotReadException("gone", e, Reason.GONE);
    } catch (SafeFetch.RefusedException e) {
      throw new NotReadException("refused", e, Reason.REFUSED);
    } catch (IOException e) {
      throw new NotReadException("not now", e, Reason.NOT_NOW);
    }
    if (!page.whole()) {
      throw NotReadException.refusal("a page too large");
    }
    if (PagePreviews.isLoginInstead(address, page.address())) {
      throw NotReadException.refusal("a login page");
    }
    return new FetchedPage(page.address(), PagePreviews.isHtml(page.contentType()), page.html());
  }
}
