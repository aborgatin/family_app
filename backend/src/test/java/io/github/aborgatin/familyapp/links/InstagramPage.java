package io.github.aborgatin.familyapp.links;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jsoup.nodes.Entities;
import org.springframework.lang.Nullable;

/**
 * A made-up page of an Instagram post for other sites to show (spec #305, ticket #312), of the
 * shape the real ones have as far as the app reads them: the kind of the post, one picture and the
 * caption in its HTML, and of anything but a single picture also the data, a string of JSON in
 * JSON.
 */
final class InstagramPage {

  static final String SITE = "https://www.instagram.com";

  /** The code of the post a page is of, unless it says another. */
  static final String CODE = "Cpost1-_";

  private static final String CAROUSEL = "GraphSidecar";
  private static final String PICTURE = "GraphImage";
  private static final String ONLY_VIDEO = "GraphVideo";

  private static final ObjectMapper JSON = new ObjectMapper();

  /** What a post shows: the address in full of the picture, or of the video's cover. */
  record Slide(String address, boolean video) {}

  private final String kind;
  private final String account;
  private final String caption;
  private final List<Slide> slides;
  private String code = CODE;
  private String form = "p";

  /** What the script has as the data; {@code null}: that of the post. */
  @Nullable private String otherData;

  private InstagramPage(String kind, String account, String caption, List<Slide> slides) {
    this.kind = kind;
    this.account = account;
    this.caption = caption;
    this.slides = slides;
    this.otherData = kind.equals(PICTURE) ? "null" : null;
  }

  static Slide picture(String address) {
    return new Slide(address, false);
  }

  static Slide video(String cover) {
    return new Slide(cover, true);
  }

  static InstagramPage carousel(String account, String caption, Slide... slides) {
    return new InstagramPage(CAROUSEL, account, caption, List.of(slides));
  }

  /** A post of one picture: its page has no data. */
  static InstagramPage single(String account, String caption, String picture) {
    return new InstagramPage(PICTURE, account, caption, List.of(picture(picture)));
  }

  /** A Reel, or a post that is only a video. */
  static InstagramPage onlyVideo(String account, String caption, String cover) {
    return new InstagramPage(ONLY_VIDEO, account, caption, List.of(video(cover)));
  }

  /** What there is instead of a post that is gone, or that a stranger may not see. */
  static String broken() {
    return page(
        "<div class=\"EmbedBrokenMedia\"><div class=\"ebmMessage\">The link may be broken.</div>"
            + "</div>",
        "null");
  }

  InstagramPage withoutData() {
    otherData = "null";
    return this;
  }

  /** The data ends in the middle. */
  InstagramPage withBrokenData() {
    otherData = written("{\"gql_data\":{");
    return this;
  }

  /** The page is of the post with this code. */
  InstagramPage withCode(String code) {
    this.code = code;
    return this;
  }

  /** How the page writes the post's own address: «p», or «reel» of a Reel, however it was asked. */
  InstagramPage named(String form) {
    this.form = form;
    return this;
  }

  /** Where the page of the post with this code is. */
  static String address(String code) {
    return SITE + "/p/" + code + "/embed/captioned/";
  }

  String html() {
    String post = SITE + "/" + form + "/" + code + "/";
    return page(
        """
        <div class="Embed" data-permalink="%1$s?utm_source=ig_embed&amp;ig_rid=A" data-media-type="%2$s">
        <div class="Header"><a class="Avatar"><img src="https://covers.example/face.jpg" alt="%3$s" /></a>
        <a class="Username"><span class="UsernameText">%3$s</span><i><u>Verified</u></i></a></div>
        <div class="Content EmbedFrame"><a class="EmbeddedMedia" href="%1$s"><img
        class="EmbeddedMediaImage" alt="Instagram post" src="%4$s"
        srcset="%4$s 1080w,%4$s&amp;s=640 640w,%4$s&amp;c=1080 1080w" /></a></div>
        <div class="HoverCard"><span class="Username">%3$s</span>
        <img src="https://covers.example/other.jpg" /></div>
        <div class="Caption"><a class="CaptionUsername" href="/%3$s/">%3$s</a><br /><br />%5$s<div
        class="CaptionComments"><a href="%1$s">View all 12 comments</a></div></div></div>
        """
            .formatted(
                post, kind, account, Entities.escape(slides.get(0).address()), markup(caption)),
        otherData == null
            ? written(written(Map.of("context", Map.of("type", kind), "gql_data", media())))
            : otherData);
  }

  /** The caption as the page writes it: its lines, and a mention or a hashtag as a link. */
  private static String markup(String caption) {
    return Entities.escape(caption)
        .replace("\n", "<br />")
        .replaceAll("([#@])([\\p{L}\\d_.]+)", "<a href=\"/explore/?q=$2\">$1$2</a>");
  }

  private Map<String, Object> media() {
    Map<String, Object> post = new LinkedHashMap<>(shown(slides.get(0)));
    post.put("__typename", kind);
    post.put("shortcode", code);
    post.put("is_video", kind.equals(ONLY_VIDEO));
    post.put("owner", Map.of("id", "7", "username", account));
    List<Map<String, Object>> captions =
        caption.isEmpty() ? List.of() : List.of(Map.of("node", Map.of("text", caption)));
    post.put("edge_media_to_caption", Map.of("edges", captions));
    if (kind.equals(CAROUSEL)) {
      post.put(
          "edge_sidecar_to_children",
          Map.of("edges", slides.stream().map(slide -> Map.of("node", shown(slide))).toList()));
    }
    return Map.of("shortcode_media", post);
  }

  private static Map<String, Object> shown(Slide slide) {
    List<Map<String, Object>> sizes =
        Stream.of("", "&s=640")
            .map(size -> Map.<String, Object>of("src", slide.address() + size))
            .toList();
    return Map.of(
        "display_url", slide.address(), "display_resources", sizes, "is_video", slide.video());
  }

  private static String written(Object value) {
    try {
      // As the site writes it into a page: a tag in it can't end the script.
      return JSON.writeValueAsString(value).replace("<", "\\u003C").replace("/", "\\/");
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String page(String body, String data) {
    return "<!DOCTYPE html><html><head><title>Instagram</title></head><body>"
        + body
        + "<script>requireLazy([\"s\"],function(s){s.handle({\"require\":[[\"Embed\",\"init\",[],"
        + "[{\"hostname\":\"www.instagram.com\",\"contextJSON\":"
        + data
        + "}]],[\"Metrics\",\"setPage\",[],[{}]]]});});</script></body></html>";
  }
}
