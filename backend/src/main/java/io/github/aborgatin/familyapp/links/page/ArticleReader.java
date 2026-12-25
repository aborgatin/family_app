package io.github.aborgatin.familyapp.links.page;

import io.github.aborgatin.familyapp.links.page.Sources.Reading.Found;
import io.github.aborgatin.familyapp.links.preview.PageFetch;
import io.github.aborgatin.familyapp.links.preview.PageFetch.FetchedPage;
import io.github.aborgatin.familyapp.links.preview.PageFetch.NotReadException;
import io.github.aborgatin.familyapp.links.preview.PageTexts;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.jsoup.nodes.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Reads an article on any site that is no source's nor YouTube's (spec #305, ticket #319), as a
 * trial: off until the operator sets {@code links.articles.enabled}. It is no {@link SourceReader}:
 * {@link Sources} asks it only of a page a Member asked for.
 */
@Component
class ArticleReader {

  /** A shorter text is what stands on a page without an article: an announcement, a notice. */
  private static final int LEAST_CHARACTERS = 400;

  private final boolean on;

  ArticleReader(@Value("${links.articles.enabled:false}") boolean on) {
    this.on = on;
  }

  boolean on() {
    return on;
  }

  /** As {@link SourceReader#read}; empty for a page without an article, or no page at all. */
  Optional<Found> read(URI address, PageFetch pages) throws NotReadException {
    FetchedPage page = pages.get(address);
    if (!page.isHtml()) {
      return Optional.empty();
    }
    String author = author(page);
    List<PagePart> parts = ArticleText.of(page);
    int characters =
        parts.stream()
            .filter(part -> part.kind() == KeptPart.Kind.PARAGRAPH)
            .mapToInt(part -> part.text().length())
            .sum();
    return characters < LEAST_CHARACTERS
        ? Optional.empty()
        : Optional.of(new Found(new KeptContent(author, parts, false), null));
  }

  /** Who wrote it, else what the site calls itself, else its host. */
  private static String author(FetchedPage page) {
    Document html = page.html();
    return Stream.of("author", "article:author", "og:site_name")
        .flatMap(
            name -> html.select("meta[name=%1$s], meta[property=%1$s]".formatted(name)).stream())
        .map(meta -> PageTexts.printable(meta.attr("content")).strip())
        .filter(name -> !name.isEmpty() && name.length() <= 100)
        .filter(name -> PageFetch.address(name).isEmpty()) // Some name their page.
        .findFirst()
        .orElseGet(() -> page.address().getHost().replaceFirst("^www\\.", ""));
  }
}
