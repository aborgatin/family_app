package io.github.aborgatin.familyapp.links.preview;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.picture.SmallPictures;
import io.github.aborgatin.familyapp.picture.UnusablePictureException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * What a web page says of itself (spec #235 "Preview"): its title and a small picture. YouTube
 * answers through its public oEmbed, any other site through its page's metadata (Open Graph,
 * Twitter's, {@code <title>}). The addresses are anybody's: everything is read by {@link
 * SafeFetch}.
 */
@Component
public class PagePreviews {

  /** What was found; neither, from a page that gives nothing. The picture is a JPEG. */
  @SuppressWarnings("ArrayRecordComponent") // Handed over once, never compared.
  public record PagePreview(@Nullable String title, @Nullable byte[] picture) {

    static final PagePreview NOTHING = new PagePreview(null, null);
  }

  /** The page couldn't be read now, and may be later. */
  public static final class NotNowException extends Exception {

    private static final long serialVersionUID = 1L;

    NotNowException(IOException cause) {
      super(cause);
    }
  }

  private static final Logger log = LoggerFactory.getLogger(PagePreviews.class);

  /** The longest title kept, in code points: as a Member's own. */
  private static final int MAX_TITLE = 300;

  /** A page's metadata is at its start, so no more of it is read. */
  private static final int MAX_PAGE_BYTES = 1024 * 1024;

  private static final int MAX_PICTURE_BYTES = 5 * 1024 * 1024;

  /**
   * Of a stranger's picture: ~12 megapixels, a phone's photo. At worst (a progressive JPEG) that
   * takes ~75 MB while it is read; a row of more pixels than {@code side} would take more. The
   * scans end what would be drawn over and over for minutes: a real photo has about ten. One
   * picture is read at a time, and never in a Recipe cover's way.
   */
  private static final SmallPictures.Limits PICTURE_LIMITS =
      new SmallPictures.Limits(12_500_000, 20_000, 200);

  /** For a row's 40 points on a phone's screen, a wide picture cut to a square. */
  private final SmallPictures pictures =
      new SmallPictures(List.of(320, 240, 160), 40 * 1024, PICTURE_LIMITS);

  private static final Pattern YOUTUBE_HOST = Pattern.compile("(.+\\.)?(youtube\\.com|youtu\\.be)");

  /** A page that asks a stranger to log in, where the redirects led. */
  private static final Pattern LOGIN_PATH =
      Pattern.compile("(?i).*/(login|signin|sign-in|sign_in)(/.*|\\.[a-z]+)?");

  private static final Pattern SPACES = Pattern.compile("[\\s\\u00A0]+");

  /** What a title can't have: control characters, halves of characters, turns of direction. */
  private static final Pattern UNPRINTABLE =
      Pattern.compile("[\\p{Cc}\\p{Cs}\\u202A-\\u202E\\u2066-\\u2069]");

  private final SafeFetch fetch;
  private final ObjectMapper json;

  PagePreviews(SafeFetch fetch, ObjectMapper json) {
    this.fetch = fetch;
    this.json = json;
  }

  /** What is found before the picture itself is fetched. */
  private record Found(@Nullable String title, Optional<URI> picture) {}

  /** Reads the page at the address: seconds, at worst twice the time limit of a fetch. */
  public PagePreview read(String address) throws NotNowException {
    Optional<URI> page = WebAddress.of(address);
    if (page.isEmpty()) {
      return PagePreview.NOTHING;
    }
    try {
      URI uri = page.get();
      Found found = YOUTUBE_HOST.matcher(uri.getHost()).matches() ? oembed(uri) : metadata(uri);
      return new PagePreview(found.title(), found.picture().map(this::picture).orElse(null));
    } catch (SafeFetch.RefusedException e) {
      return PagePreview.NOTHING;
    } catch (IOException e) {
      throw new NotNowException(e);
    }
  }

  private Found oembed(URI video) throws IOException {
    URI question =
        URI.create(
            "https://www.youtube.com/oembed?format=json&url="
                + URLEncoder.encode(video.toString(), StandardCharsets.UTF_8));
    JsonNode answer = json.readTree(fetch.get(question, "application/json", MAX_PAGE_BYTES).body());
    return new Found(
        title(answer.path("title").asText()), WebAddress.of(answer.path("thumbnail_url").asText()));
  }

  private Found metadata(URI address) throws IOException {
    SafeFetch.Fetched page = fetch.get(address, "text/html,application/xhtml+xml", MAX_PAGE_BYTES);
    if (!isHtml(page.contentType()) || isLoginInstead(address, page.address())) {
      return new Found(null, Optional.empty());
    }
    // Without a charset in the header jsoup finds the page's own.
    Document html =
        Jsoup.parse(
            new ByteArrayInputStream(page.body()),
            SafeFetch.charset(page.contentType()),
            page.address().toString());
    String title =
        first(
            title(meta(html, "og:title")), title(meta(html, "twitter:title")), title(html.title()));
    if (title != null && namesOnlyTheSite(title, html, address)) {
      return new Found(null, Optional.empty());
    }
    String picture =
        first(meta(html, "og:image"), meta(html, "og:image:url"), meta(html, "twitter:image"));
    return new Found(title, WebAddress.of(page.address(), picture));
  }

  /** A picture that can't be had leaves the preview without one: it isn't tried again. */
  @Nullable
  private byte[] picture(URI address) {
    try {
      SafeFetch.Fetched file = fetch.get(address, "image/jpeg,image/png", MAX_PICTURE_BYTES);
      return file.whole() ? pictures.of(file.body()) : null;
    } catch (IOException | UnusablePictureException e) {
      log.debug("No picture for a Link's preview", e);
      return null;
    }
  }

  private static boolean isHtml(@Nullable String contentType) {
    return SafeFetch.mediaType(contentType)
        .map(type -> type.equals("text/html") || type.equals("application/xhtml+xml"))
        .orElse(true);
  }

  private static boolean isLoginInstead(URI asked, URI answered) {
    return !LOGIN_PATH.matcher(asked.getPath()).matches()
        && LOGIN_PATH.matcher(answered.getPath()).matches();
  }

  /**
   * Whether the title of a page inside a site is no more than the site's name, as Instagram answers
   * a stranger: the Link's address or note says more, and its picture would be a logo.
   */
  private static boolean namesOnlyTheSite(String title, Document html, URI address) {
    if (address.getPath().equals("/")) {
      return false;
    }
    String name = title.toLowerCase(Locale.ROOT);
    String site = title(meta(html, "og:site_name"));
    String host = address.getHost().toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "");
    return name.equals(host)
        || name.equals(host.replaceFirst("\\.[^.]+$", ""))
        || (site != null && name.equals(site.toLowerCase(Locale.ROOT)));
  }

  @Nullable
  private static String meta(Document html, String name) {
    return html.select("meta[property=%1$s], meta[name=%1$s]".formatted(name)).stream()
        .map(meta -> meta.attr("content"))
        .filter(content -> !content.isBlank())
        .findFirst()
        .orElse(null);
  }

  /** The text on one line, not too long; {@code null} when nothing of it is left. */
  @Nullable
  private static String title(@Nullable String text) {
    if (text == null) {
      return null;
    }
    String title = UNPRINTABLE.matcher(SPACES.matcher(text).replaceAll(" ")).replaceAll("").strip();
    if (title.codePointCount(0, title.length()) > MAX_TITLE) {
      title = title.substring(0, title.offsetByCodePoints(0, MAX_TITLE)).strip();
    }
    return title.isEmpty() ? null : title;
  }

  @Nullable
  private static String first(@Nullable String... texts) {
    for (String text : texts) {
      if (text != null) {
        return text;
      }
    }
    return null;
  }
}
