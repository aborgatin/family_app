package io.github.aborgatin.familyapp.links.page;

import io.github.aborgatin.familyapp.links.preview.PageFetch.FetchedPage;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.springframework.lang.Nullable;

/**
 * Finds the text of an article among all a page has, and cuts it into the parts of a Kept page. No
 * site is known here, so it goes by what most pages have in common: what surely isn't the text goes
 * first; then the text is where most of the words outside links are.
 */
final class ArticleText {

  /** Never the text of an article, whatever is in it. */
  private static final String NEVER =
      "script, style, noscript, template, iframe, object, embed, svg, canvas, audio, video, button,"
          + " input, select, textarea, dialog, nav, [role=navigation], [role=dialog], [role=search]";

  /** What nobody sees on the page; what only a style sheet hides can't be told. */
  private static final String HIDDEN =
      "[hidden], [aria-hidden=true], [style~=(?i)display\\s*:\\s*none],"
          + " [style~=(?i)visibility\\s*:\\s*hidden], .sr-only, .visually-hidden,"
          + " .screen-reader-text";

  /** Around the text, unless the text itself is in it. */
  private static final String AROUND =
      "aside, footer, header, form, [role=complementary], [role=contentinfo], [role=banner]";

  /** The same, by the words of a class or an id. */
  private static final Pattern AROUND_NAME =
      Pattern.compile(
          "(?i)(^|[\\s_-])(ads?|advert\\w*|adfox|banner|promo|sponsor\\w*|sidebar|related|recommend\\w*"
              + "|read-?(more|also)|shar(e|ing)|socials?|subscri\\w*|newsletter|cookies?|consent"
              + "|popup|modal|breadcrumbs?|menu|navbar|tags|pagination|rating|reactions?|taboola"
              + "|outbrain)([\\s_-]|$)");

  private static final Pattern COMMENTS =
      Pattern.compile("(?i)(^|[\\s_-])(comments?(-?list)?|disqus\\w*)([\\s_-]|$)");

  /** What the article itself is in, whatever its class says. */
  private static final String ARTICLE = "article, main, [itemprop=articleBody], h1";

  /** Fewer characters in a row are a label, a date or a button. */
  private static final int A_SENTENCE = 40;

  private static final Pattern SENTENCE_END = Pattern.compile("[.!?…:;][\"»”)]*$");

  private static final Set<String> HEADINGS = Set.of("h1", "h2", "h3", "h4", "h5", "h6");

  /** A line that only names what was beside it. */
  private static final Pattern LABEL =
      Pattern.compile("(?iu)(реклама|advertisement|поделиться|share|читайте также|read more)[:.]?");

  private static final Pattern EMOJI = Pattern.compile("(?i)(^|[\\s_-])(emoji|smiley?)([\\s_-]|$)");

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
  private static final int WIDE_ENOUGH = 1600;

  private static final int AN_ICON = 100;

  /** An address may have commas of its own. */
  private static final Pattern BETWEEN_CANDIDATES = Pattern.compile("(?<=\\s\\d{1,5}[wx]),|,\\s+");

  /** In pixels, or so many times the usual. */
  private static final Pattern WIDTH = Pattern.compile("\\d{1,5}(\\.\\d{1,5})?[wx]");

  private final FetchedPage page;
  private final List<PagePart> parts = new ArrayList<>();
  private final Set<URI> pictures = new HashSet<>();

  /** The paragraph being read, and how much of it is links. */
  private final StringBuilder text = new StringBuilder();

  private int linked;

  private ArticleText(FetchedPage page) {
    this.page = page;
  }

  /** The parts of the article on the page, its title first; it takes the page apart. */
  static List<PagePart> of(FetchedPage page) {
    return new ArticleText(page).read();
  }

  private List<PagePart> read() {
    Document html = page.html();
    String title = title(html);
    clean(html.body());
    Element main = main(html.body());
    children(main);
    endParagraph();
    addTitle(title);
    dropLabels();
    return parts;
  }

  /**
   * What stands before the first sentence and after the last isn't the text: an author, a date, a
   * heading of what isn't kept. The title and the pictures stay.
   */
  private void dropLabels() {
    List<Integer> sentences =
        IntStream.range(0, parts.size()).filter(at -> isSentence(parts.get(at))).boxed().toList();
    if (sentences.isEmpty()) {
      return;
    }
    int first = sentences.get(0);
    int last = sentences.get(sentences.size() - 1);
    for (int at = parts.size() - 1; at > 0; at--) {
      boolean outside = at < first || at > last;
      boolean heading = at < first && parts.get(at).kind() == KeptPart.Kind.HEADING;
      if (outside && !heading && parts.get(at).kind() != KeptPart.Kind.PICTURE) {
        parts.remove(at);
      }
    }
  }

  private static boolean isSentence(PagePart part) {
    return part.kind() == KeptPart.Kind.PARAGRAPH
        && (part.text().length() >= A_SENTENCE || SENTENCE_END.matcher(part.text()).find());
  }

  /** What the page calls itself for others, else its first heading; that may be the site's name. */
  private static String title(Document html) {
    String shared = line(html.select("meta[property=og:title]").attr("content"));
    return html.select("h1").stream()
        .map(heading -> line(heading.text()))
        .filter(heading -> !heading.isEmpty())
        .filter(heading -> shared.isEmpty() || shared.contains(heading) || heading.contains(shared))
        .findFirst()
        .orElse(shared);
  }

  /** The title first, and nothing that stood over it but pictures: a date, a section's name. */
  private void addTitle(String title) {
    if (title.isEmpty()) {
      return;
    }
    for (int i = 0; i < parts.size(); i++) {
      PagePart part = parts.get(i);
      if (part.kind() == KeptPart.Kind.HEADING && line(part.text()).equals(title)) {
        List<PagePart> before = parts.subList(0, i + 1);
        before.removeIf(one -> one.kind() != KeptPart.Kind.PICTURE);
        break;
      }
    }
    parts.add(0, PagePart.heading(title));
  }

  private static void clean(Element body) {
    body.select(NEVER).remove();
    body.select(HIDDEN).stream().filter(element -> !element.equals(body)).forEach(Node::remove);
    for (Element element : body.select("*")) {
      boolean around =
          element.is(AROUND) || AROUND_NAME.matcher(names(element)).find() || isComments(element);
      if (!element.equals(body) && around && !element.is(ARTICLE) && !holdsArticle(element)) {
        element.remove();
      }
    }
  }

  /** Several {@code article}s are comments, or lead to other articles. */
  private static boolean holdsArticle(Element element) {
    return element.selectFirst("main, h1, [itemprop=articleBody]") != null
        || (element.select("article").size() == 1 && !isComments(element));
  }

  private static boolean isComments(Element element) {
    return COMMENTS.matcher(names(element)).find();
  }

  private static String names(Element element) {
    return element.className() + " " + element.id();
  }

  /** The innermost element of several blocks that has nearly all of the text. */
  private static Element main(Element body) {
    Map<Element, Integer> sentences = sentences(body);
    int all = sentences.getOrDefault(body, 0);
    Element main =
        body.select("[itemprop=articleBody], article").stream()
            .filter(element -> sentences.getOrDefault(element, 0) * 2 > all)
            .max(Comparator.comparingInt(element -> sentences.getOrDefault(element, 0)))
            .orElse(body);
    while (true) {
      int here = sentences.getOrDefault(main, 0);
      Optional<Element> inner =
          main.children().stream()
              .filter(child -> child.children().stream().anyMatch(Element::isBlock))
              .filter(child -> here > 0 && sentences.getOrDefault(child, 0) * 10 >= here * 9)
              .findFirst();
      if (inner.isEmpty()) {
        return main;
      }
      main = inner.get();
    }
  }

  /** How many characters of sentences outside links each element has, all inside it together. */
  private static Map<Element, Integer> sentences(Element body) {
    Map<Element, Integer> own = new HashMap<>();
    body.traverse(
        (node, depth) -> {
          if (node instanceof TextNode words && !words.isBlank()) {
            Element block = words.parent() == null ? body : words.parent();
            boolean link = false;
            while (!block.equals(body) && !block.isBlock()) {
              link |= block.normalName().equals("a");
              block = block.parent();
            }
            if (!link) {
              own.merge(block, words.text().strip().length(), Integer::sum);
            }
          }
        });
    Map<Element, Integer> all = new HashMap<>();
    own.forEach(
        (block, characters) -> {
          if (characters >= A_SENTENCE) {
            for (Element at = block; at != null; at = at.parent()) {
              all.merge(at, characters, Integer::sum);
            }
          }
        });
    return all;
  }

  private void children(Element element) {
    element.childNodes().forEach(this::read);
  }

  private void read(Node node) {
    if (node instanceof TextNode words) {
      add(words.text(), words);
      return;
    }
    if (!(node instanceof Element element)) {
      return;
    }
    String name = element.normalName();
    if (HEADINGS.contains(name)) {
      endParagraph();
      heading(element);
      return;
    }
    switch (name) {
      case "br" -> text.append('\n');
      case "img" -> picture(element);
      case "figure" -> figure(element);
      case "ul", "ol" -> list(element);
      case "table" -> table(element);
      case "pre" -> {
        endParagraph();
        paragraph(element.wholeText().replaceFirst("^\\R", "").stripTrailing());
      }
      default -> {
        if (element.isBlock()) {
          endParagraph();
          children(element);
          endParagraph();
        } else {
          children(element);
        }
      }
    }
  }

  private void add(String words, TextNode node) {
    text.append(words);
    if (node.parent() != null && node.parent().closest("a") != null) {
      linked += words.strip().length();
    }
  }

  private void heading(Element element) {
    String heading = line(element.text());
    if (!heading.isEmpty()) {
      parts.add(PagePart.heading(heading));
    }
    element.select("img").forEach(this::picture);
  }

  /** One that is nearly only a link leads away, to another article mostly. */
  private void endParagraph() {
    String paragraph = lines(text.toString());
    boolean leadsAway = linked * 10 > paragraph.length() * 8;
    text.setLength(0);
    linked = 0;
    if (leadsAway) {
      dropHeading();
    } else if (!LABEL.matcher(paragraph).matches()) {
      paragraph(paragraph);
    }
  }

  private void paragraph(String paragraph) {
    if (!paragraph.isBlank()) {
      parts.add(PagePart.paragraph(paragraph));
    }
  }

  /** What stood under it isn't kept: «Читайте также». */
  private void dropHeading() {
    if (!parts.isEmpty() && last().kind() == KeptPart.Kind.HEADING) {
      parts.remove(parts.size() - 1);
    }
  }

  private PagePart last() {
    return parts.get(parts.size() - 1);
  }

  /** One paragraph, a line an entry; none of a list of links. */
  private void list(Element list) {
    endParagraph();
    int words = line(list.text()).length();
    int links = list.select("a").stream().mapToInt(link -> line(link.text()).length()).sum();
    if (links * 10 > words * 6) {
      dropHeading();
      return;
    }
    paragraph(String.join("\n", entries(list, "")));
    list.select("img").forEach(this::picture);
  }

  private static List<String> entries(Element list, String indent) {
    List<String> lines = new ArrayList<>();
    int number = list.normalName().equals("ol") ? 1 : 0;
    for (Element entry : list.children()) {
      List<Element> inner =
          entry.select("ul, ol").stream().filter(one -> !one.equals(entry)).toList();
      Element own = entry.clone();
      own.select("ul, ol").stream().filter(one -> !one.equals(own)).forEach(Node::remove);
      String said = line(own.text());
      if (!said.isEmpty()) {
        lines.add(indent + (number > 0 ? number++ + ". " : "• ") + said);
      }
      inner.stream()
          .filter(one -> one.parents().stream().noneMatch(inner::contains))
          .forEach(one -> lines.addAll(entries(one, indent + "  ")));
    }
    return lines;
  }

  /** A line a row; one that only lays the page out is read as any other element. */
  private void table(Element table) {
    endParagraph();
    if (table.selectFirst("table table, img, h1, h2, h3, h4, ul, ol, p + p") != null) {
      children(table);
      endParagraph();
      return;
    }
    paragraph(
        table.select("tr").stream()
            .map(
                row ->
                    row.select("th, td").stream()
                        .map(cell -> line(cell.text()))
                        .filter(cell -> !cell.isEmpty())
                        .collect(Collectors.joining(" | ")))
            .filter(row -> !row.isEmpty())
            .collect(Collectors.joining("\n")));
  }

  /** The caption goes with the last of its pictures. */
  private void figure(Element figure) {
    endParagraph();
    int before = parts.size();
    figure.select("img").forEach(this::picture);
    if (parts.size() == before) {
      children(figure);
      endParagraph();
      return;
    }
    String caption =
        figure.select("figcaption").stream()
            .map(one -> line(one.text()))
            .collect(Collectors.joining("\n"));
    PagePart last = parts.remove(parts.size() - 1);
    parts.add(PagePart.picture(last.media().get(0), caption));
  }

  private void picture(Element image) {
    if (EMOJI.matcher(image.className()).find()) {
      text.append(image.attr("alt"));
      return;
    }
    if (isIcon(image) || leadsAway(image)) {
      return;
    }
    address(image)
        .filter(pictures::add)
        .ifPresent(
            address -> {
              endParagraph();
              parts.add(PagePart.picture(PageMedia.picture(address), ""));
            });
  }

  private static boolean isIcon(Element image) {
    return List.of("width", "height").stream()
        .map(image::attr)
        .anyMatch(size -> size.matches("\\d{1,4}(px)?") && number(size) < AN_ICON);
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

  private Optional<URI> address(Element image) {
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

  private static int number(String size) {
    return Integer.parseInt(size.toLowerCase(Locale.ROOT).replace("px", ""));
  }

  private static String line(String text) {
    return text.replaceAll("[\\s\\u00a0]+", " ").strip();
  }

  /** The text as a browser shows it: the page's own breaks and spaces are none, `br`s are. */
  private static String lines(String text) {
    return text.replaceAll("[ \\t\\u00a0]+", " ")
        .replaceAll(" ?\\n ?", "\n")
        .replaceAll("\\n{3,}", "\n\n")
        .strip();
  }
}
