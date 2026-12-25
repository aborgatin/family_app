package io.github.aborgatin.familyapp.links.page;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.links.preview.PageFetch;
import io.github.aborgatin.familyapp.links.preview.PageFetch.NotReadException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

/**
 * Instagram, by the page it has of a post for other sites to show: the post's own page has only a
 * title and one picture. Its main element says what kind of post it is, and shows its first picture,
 * its account and its caption. Of a carousel a script has all of it as data, every slide too: a
 * string of JSON in JSON. A post of one picture has no such data, and is whole without it.
 */
@Component
class InstagramReader implements SourceReader {

  private static final Pattern POST = Pattern.compile("/p/([\\w-]+)(/.*)?");

  /** What the data comes after, in a script. */
  private static final String DATA = "\"contextJSON\":";

  private static final String CAROUSEL = "GraphSidecar";

  private final ObjectMapper json;

  InstagramReader(ObjectMapper json) {
    this.json = json;
  }

  @Override
  public boolean knows(URI address) {
    return address.getHost().equals("www.instagram.com")
        && POST.matcher(address.getPath()).matches();
  }

  @Override
  public Optional<KeptContent> read(URI address, PageFetch pages) throws NotReadException {
    Matcher named = POST.matcher(address.getPath());
    if (!named.matches()) {
      return Optional.empty();
    }
    URI page = URI.create("https://www.instagram.com/p/" + named.group(1) + "/embed/captioned/");
    Document html = pages.get(page).html();
    Element post = html.selectFirst(".Embed[data-media-type]");
    if (post == null) {
      throw NotReadException.refusal("a page without the post");
    }
    JsonNode data = data(html);
    List<PageMedia> slides = slides(data);
    return Optional.of(slides.isEmpty() ? shown(post) : content(data, slides));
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
  private static KeptContent shown(Element post) {
    String picture = post.select(".EmbeddedMediaImage").attr("src");
    Element caption = post.selectFirst(".Caption");
    String text = "";
    if (caption != null) {
      caption.select(".CaptionUsername, .CaptionComments").remove();
      text = caption.wholeText();
    }
    return new KeptContent(
        post.select(".Header .UsernameText").text(),
        List.of(PagePart.post(text, List.of(PageMedia.of(KeptMedia.Kind.PICTURE, picture)))),
        post.attr("data-media-type").equals(CAROUSEL));
  }
}
