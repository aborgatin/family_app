package io.github.aborgatin.familyapp.links.page;

import io.github.aborgatin.familyapp.links.preview.PageFetch.FetchedPage;
import io.github.aborgatin.familyapp.links.preview.PictureFetch;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jsoup.nodes.Element;
import org.springframework.lang.Nullable;

/**
 * Tells the pictures of an article from icons and other articles' pictures, and where each is read
 * from, of all the sizes, formats and late addresses a page may write ({@link ArticleText}).
 */
final class ArticlePictures {

  private static final Pattern PICTURE_FILE =
      Pattern.compile("(?i).*\\.(jpe?g|png|webp|gif|avif)([?#].*)?");

  /** Drawn by code, or in the page itself: signs and places kept for a picture. */
  private static final Pattern NO_PHOTO = Pattern.compile("(?i)data:.*|.*\\.svg([?#].*)?");

  /** What the app can't store; asked for only when the page has nothing else. */
  private static final Pattern NEW_FORMAT = Pattern.compile("(?i).*[./=](webp|avif)([?#&].*)?");

  /** Where a page that gets its pictures late keeps their addresses. */
  private static final List<String> SETS = List.of("srcset", "data-srcset", "data-lazy-srcset");

  private static final List<String> SOURCES =
      List.of("data-src", "data-original", "data-lazy-src", "src");

  /** As wide as the app keeps pictures; the original may be too large to be got. */
  private static final int WIDE_ENOUGH = PictureFetch.LONGEST_SIDE;

  private static final int AN_ICON = 100;

  /** An address may have commas of its own. */
  private static final Pattern BETWEEN_CANDIDATES = Pattern.compile("(?<=\\s\\d{1,5}[wx]),|,\\s+");

  /** In pixels, or so many times the usual. */
  private static final Pattern WIDTH = Pattern.compile("\\d{1,5}(\\.\\d{1,5})?[wx]");

  private final FetchedPage page;

  ArticlePictures(FetchedPage page) {
    this.page = page;
  }

  /** Where the {@code img} is read from; empty for one that is no picture of the article. */
  Optional<URI> address(Element image) {
    if (isIcon(image) || leadsAway(image)) {
      return Optional.empty();
    }
    List<Element> written = new ArrayList<>();
    written.add(image);
    if (image.parent() != null && image.parent().normalName().equals("picture")) {
      written.addAll(image.parent().select("source"));
    }
    List<String> all = new ArrayList<>();
    for (Element one : written) {
      SETS.stream().map(set -> widest(one.attr(set))).filter(a -> a != null).forEach(all::add);
    }
    SOURCES.stream().map(image::attr).filter(address -> !address.isBlank()).forEach(all::add);
    all.removeIf(address -> NO_PHOTO.matcher(address).matches());
    return all.stream()
        .filter(address -> !NEW_FORMAT.matcher(address).matches())
        .findFirst()
        .or(() -> all.stream().findFirst())
        .flatMap(page::address);
  }

  private static boolean isIcon(Element image) {
    return List.of("width", "height").stream()
        .map(image::attr)
        .anyMatch(size -> size.matches("\\d{1,4}(px)?") && number(size) < AN_ICON);
  }

  private static int number(String size) {
    return Integer.parseInt(size.toLowerCase(Locale.ROOT).replace("px", ""));
  }

  /** Whether it is of another article, and leads there; not to its own larger copy. */
  private boolean leadsAway(Element image) {
    Element link = image.closest("a[href]");
    if (link == null) {
      return false;
    }
    String to = link.attr("href");
    return !to.startsWith("#")
        && !PICTURE_FILE.matcher(to).matches()
        && page.address(to).filter(address -> !address.equals(page.address())).isPresent();
  }

  /** Of a {@code srcset}: the narrowest that is {@link #WIDE_ENOUGH}, else the widest. */
  @Nullable
  private static String widest(String set) {
    String best = null;
    double bestWidth = -1;
    for (String candidate : BETWEEN_CANDIDATES.split(set.strip(), -1)) {
      String[] written = candidate.strip().split("\\s+", 2);
      double width =
          written.length == 2 && WIDTH.matcher(written[1]).matches()
              ? Double.parseDouble(written[1].substring(0, written[1].length() - 1))
              : 1;
      boolean better =
          bestWidth < WIDE_ENOUGH ? width > bestWidth : width >= WIDE_ENOUGH && width < bestWidth;
      if (better && !written[0].isEmpty()) {
        best = written[0];
        bestWidth = width;
      }
    }
    return best;
  }
}
