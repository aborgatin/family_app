package io.github.aborgatin.familyapp.links.page;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.links.page.Sources.Reading.Found;
import io.github.aborgatin.familyapp.links.preview.PageFetch;
import io.github.aborgatin.familyapp.links.preview.PageFetch.NotReadException;
import io.github.aborgatin.familyapp.links.preview.PageTexts;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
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

  /** Maybe after its account's name. */
  private static final Pattern POST = Pattern.compile("(/[^/]+)?/p/([\\w-]+)(/.*)?");

  /** A Reel, also as it is shared: always only a video. */
  private static final Pattern VIDEO =
      Pattern.compile("(/[^/]+)?/(reels?|tv)/(?!audio/)[\\w-]+(/.*)?");

  /** Short forms, which redirect to the post's own. */
  private static final Pattern SHARED = Pattern.compile("/share/(p/)?[\\w-]+(/.*)?");

  /** What the data comes after, in a script. */
  private static final String BEFORE_DATA = "\"contextJSON\":";

  /** Where the main element says what kind of post it is. */
  private static final String KIND = "data-media-type";

  private static final String CAROUSEL = "GraphSidecar";

  private static final String ONLY_VIDEO = "GraphVideo";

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
    return PageTexts.isInstagram(address.toString());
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
    Element post = html.selectFirst(".Embed[" + KIND + "]");
    if (post == null || !post.attr("data-permalink").contains("/" + code + "/")) {
      throw NotReadException.refusal("a page without the post");
    }
    if (post.attr(KIND).equals(ONLY_VIDEO)) {
      return Optional.empty();
    }
    JsonNode data = dataOfPost(html);
    List<PageMedia> slides = slides(data);
    KeptContent content = slides.isEmpty() ? shown(post) : content(data, slides);
    if (content.author().isBlank()) {
      throw NotReadException.refusal("a post without its author");
    }
    return Optional.of(content);
  }

  /** What the page's data says of the post; a missing node when it has none. */
  private JsonNode dataOfPost(Document html) {
    for (Element script : html.select("script")) {
      String code = script.data();
      int start = code.indexOf(BEFORE_DATA);
      if (start >= 0) {
        try {
          // The script goes on after the string, which ends the reading of it.
          String written = json.readTree(code.substring(start + BEFORE_DATA.length())).asText();
          return json.readTree(written).path("gql_data").path("shortcode_media");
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
    return new KeptContent(
        post.select(".Header .UsernameText").text(),
        List.of(PagePart.post(shownCaption(post), List.of(picture))),
        post.attr(KIND).equals(CAROUSEL));
  }

  /** The caption without the account's name before it and the link to the comments after. */
  private static String shownCaption(Element post) {
    Element caption = post.selectFirst(".Caption");
    if (caption == null) {
      return "";
    }
    Element text = caption.clone();
    text.select(".CaptionUsername, .CaptionComments").remove();
    return text.wholeText();
  }
}
