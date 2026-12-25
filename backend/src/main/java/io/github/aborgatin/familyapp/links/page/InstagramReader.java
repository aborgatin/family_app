package io.github.aborgatin.familyapp.links.page;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.links.page.Sources.Reading.Found;
import io.github.aborgatin.familyapp.links.preview.PageFetch;
import io.github.aborgatin.familyapp.links.preview.PageFetch.NotReadException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

/**
 * Instagram, by the page it has of a post for other sites to show: the post's own page has only a
 * title and one picture. Its main element says what kind of post it is, and shows its first
 * picture, its account and its caption. Of a carousel a script has all of it as data, every slide
 * too: a string of JSON in JSON. A post of one picture has no such data, and is whole without it.
 */
@Component
class InstagramReader implements SourceReader {

  private static final Pattern HOST =
      Pattern.compile("((www|m)\\.)?instagram\\.com|(www\\.)?instagr\\.am");

  /** Maybe after its account's name. */
  private static final Pattern POST = Pattern.compile("(/[^/]+)?/p/([\\w-]+)(/.*)?");

  /** A Reel, also as it is shared: always only a video. */
  private static final Pattern VIDEO =
      Pattern.compile("(/[^/]+)?/(reels?|tv)/(?!audio/)[\\w-]+(/.*)?");

  /** Short forms, which redirect to the post's own. */
  private static final Pattern SHARED = Pattern.compile("/share/(p/)?[\\w-]+(/.*)?");

  /** What the data comes after, in a script. */
  private static final String DATA = "\"contextJSON\":";

  private static final String CAROUSEL = "GraphSidecar";

  private final ObjectMapper json;

  InstagramReader(ObjectMapper json) {
    this.json = json;
  }

  @Override
  public boolean knows(URI address) {
    String path = address.getPath();
    return isInstagram(address)
        && Stream.of(POST, VIDEO, SHARED).anyMatch(form -> form.matcher(path).matches());
  }

  private static boolean isInstagram(URI address) {
    return HOST.matcher(address.getHost().toLowerCase(Locale.ROOT)).matches();
  }

  /** Nothing is asked about a Reel, so that no failure is told of what has nothing to keep. */
  @Override
  public Optional<Found> read(URI address, PageFetch pages) throws NotReadException {
    if (VIDEO.matcher(address.getPath()).matches()) {
      return Optional.empty();
    }
    boolean shared = SHARED.matcher(address.getPath()).matches();
    Matcher post = POST.matcher((shared ? ledTo(address, pages) : address).getPath());
    return post.matches()
        ? post(post.group(2), pages).map(content -> new Found(content, null))
        : Optional.empty();
  }

  /** Where the shared address redirects to: a post, or something else of Instagram's. */
  private static URI ledTo(URI shared, PageFetch pages) throws NotReadException {
    URI address = pages.get(shared).address();
    if (!isInstagram(address) || SHARED.matcher(address.getPath()).matches()) {
      throw NotReadException.refusal("not led to the post");
    }
    return address;
  }

  private Optional<KeptContent> post(String code, PageFetch pages) throws NotReadException {
    URI page = URI.create("https://www.instagram.com/p/" + code + "/embed/captioned/");
    Document html = pages.get(page).html();
    Element post = html.selectFirst(".Embed[data-media-type]");
    if (post == null || !post.attr("data-permalink").contains("/" + code + "/")) {
      throw NotReadException.refusal("a page without the post");
    }
    if (post.attr("data-media-type").equals("GraphVideo")) {
      return Optional.empty();
    }
    JsonNode data = data(html);
    List<PageMedia> slides = slides(data);
    KeptContent content = slides.isEmpty() ? shown(post) : content(data, slides);
    if (content.author().isBlank()) {
      throw NotReadException.refusal("a post without its author");
    }
    return Optional.of(content);
  }

  /** What the page's data says of the post; a missing node when it has none. */
  private JsonNode data(Document html) {
    for (Element script : html.select("script")) {
      String code = script.data();
      int start = code.indexOf(DATA);
      if (start >= 0) {
        try {
          // The script goes on after the string, which ends the reading of it.
          String data = json.readTree(code.substring(start + DATA.length())).asText();
          return json.readTree(data).path("gql_data").path("shortcode_media");
        } catch (JsonProcessingException e) {
          break; // As if there were none: the page still shows something.
        }
      }
    }
    return json.missingNode();
  }

  /** The slides of a carousel, in order, a video by its cover. */
  private static List<PageMedia> slides(JsonNode data) {
    List<PageMedia> slides = new ArrayList<>();
    for (JsonNode edge : data.path("edge_sidecar_to_children").path("edges")) {
      JsonNode slide = edge.path("node");
      boolean video = slide.path("is_video").asBoolean();
      slides.add(
          PageMedia.of(
              video ? KeptMedia.Kind.VIDEO : KeptMedia.Kind.PICTURE,
              slide.path("display_url").asText()));
    }
    return slides;
  }

  private static KeptContent content(JsonNode data, List<PageMedia> slides) {
    String caption =
        data.path("edge_media_to_caption").path("edges").path(0).path("node").path("text").asText();
    return new KeptContent(
        data.path("owner").path("username").asText(),
        List.of(PagePart.post(caption, slides)),
        false);
  }

  /** What the page itself shows: one picture, which is all of the post unless it is a carousel. */
  private static KeptContent shown(Element post) throws NotReadException {
    PageMedia picture =
        PageMedia.of(KeptMedia.Kind.PICTURE, post.select(".EmbeddedMediaImage").attr("src"));
    if (picture.picture().isEmpty()) {
      throw NotReadException.refusal("a post without its picture");
    }
    Element caption = post.selectFirst(".Caption");
    String text = "";
    if (caption != null) {
      caption.select(".CaptionUsername, .CaptionComments").remove();
      text = caption.wholeText();
    }
    return new KeptContent(
        post.select(".Header .UsernameText").text(),
        List.of(PagePart.post(text, List.of(picture))),
        post.attr("data-media-type").equals(CAROUSEL));
  }
}
