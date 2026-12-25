package io.github.aborgatin.familyapp.links.page;

import io.github.aborgatin.familyapp.links.preview.PageFetch;
import io.github.aborgatin.familyapp.links.preview.PageFetch.NotReadException;
import io.github.aborgatin.familyapp.links.preview.PageFetch.Reason;
import io.github.aborgatin.familyapp.links.preview.PagePreviews;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The sources whose posts the app keeps, every {@link SourceReader}, and on any other site but
 * YouTube articles ({@link ArticleReader}).
 */
@Component
public class Sources {

  /** What came of reading an address. */
  public sealed interface Reading {

    /**
     * What to keep, within the limits.
     *
     * @param stopped why the pages with the rest of it weren't read; {@code null} when none failed
     */
    record Found(KeptContent content, @Nullable Reason stopped) implements Reading {

      /** Whether asking again may give the rest. */
      public boolean mayGoOn() {
        return stopped == Reason.NOT_NOW || stopped == Reason.REFUSED;
      }
    }

    /** The page is there and has nothing to keep; asking again would change nothing. */
    record Nothing() implements Reading {}

    /** The source doesn't give the post to this server. */
    record Refused() implements Reading {}

    /** No answer, or a failure of the source's own. */
    record NotNow() implements Reading {}
  }

  private final List<SourceReader> readers;
  private final ArticleReader articles;
  private final PageFetch pages;

  Sources(List<SourceReader> readers, ArticleReader articles, PageFetch pages) {
    this.readers = readers;
    this.articles = articles;
    this.pages = pages;
  }

  /** Whether the address is one of a source's posts, as far as it says itself. */
  public boolean know(@Nullable String address) {
    return PageFetch.address(address).flatMap(this::readerOf).isPresent();
  }

  /** Whether the trial of keeping articles is on. */
  public boolean keepsArticles() {
    return articles.on();
  }

  /**
   * Whether the page at the address may be read as an article when a Member asks: the trial is on,
   * and the site has articles: it is no source's, nor YouTube's. {@link #know} never says so of
   * one: nothing is read by itself.
   */
  public boolean mayHaveArticle(@Nullable String address) {
    return articles.on() && isWhereArticlesAre(address);
  }

  /**
   * Whether the page at the address would be read as an article, but the trial is off: one asked
   * for before it ended is not to be had any more, here or at home.
   */
  public boolean isArticleTurnedOff(String address) {
    return !articles.on() && isWhereArticlesAre(address);
  }

  /** Whether it is the address of a page, on a site that may have articles. */
  private boolean isWhereArticlesAre(@Nullable String address) {
    return PageFetch.address(address).filter(page -> !hasNoArticles(page)).isPresent();
  }

  /** Whether the site is a source's, with posts, or YouTube's, with videos. */
  private boolean hasNoArticles(URI address) {
    return PagePreviews.isYouTube(address)
        || readers.stream().anyMatch(reader -> reader.isAtSource(address));
  }

  /** Whether the app gets the videos of the address's site itself, not the Downloader. */
  public boolean giveVideos(@Nullable String address) {
    return PageFetch.address(address)
        .filter(page -> readers.stream().anyMatch(reader -> reader.givesVideos(page)))
        .isPresent();
  }

  /** Reads the post or the article at the address: seconds, or a few pages' worth of them. */
  public Reading read(String address) {
    return read(address, pages);
  }

  /** {@link #read(String)}, the pages got this way. */
  public Reading read(String address, PageFetch pages) {
    Optional<URI> page = PageFetch.address(address);
    if (page.isEmpty()) {
      return new Reading.Nothing();
    }
    Optional<SourceReader> reader = readerOf(page.get());
    if (reader.isPresent()) {
      return read(() -> reader.get().read(page.get(), pages));
    }
    if (hasNoArticles(page.get())) {
      return new Reading.Nothing();
    }
    if (!articles.on()) {
      return new Reading.Refused(); // Whoever reads asks isArticleTurnedOff first.
    }
    return read(() -> articles.read(page.get(), pages));
  }

  /** A {@link SourceReader#read}, or the same of an article. */
  @FunctionalInterface
  private interface PageRead {
    Optional<Reading.Found> read() throws NotReadException;
  }

  private static Reading read(PageRead page) {
    try {
      return page.read()
          .<Reading>map(found -> new Reading.Found(found.content().fitted(), found.stopped()))
          .orElseGet(Reading.Nothing::new);
    } catch (NotReadException e) {
      return e.reason() == Reason.NOT_NOW ? new Reading.NotNow() : new Reading.Refused();
    }
  }

  private Optional<SourceReader> readerOf(URI address) {
    return readers.stream().filter(reader -> reader.knows(address)).findFirst();
  }
}
