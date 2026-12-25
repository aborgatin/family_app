package io.github.aborgatin.familyapp.links.page;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.links.preview.PageFetch;
import io.github.aborgatin.familyapp.links.preview.PageFetch.FetchedPage;
import io.github.aborgatin.familyapp.links.preview.PageFetch.NotReadException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

/**
 * Threads. A post's page carries its data in blocks of JSON, deep in nodes whose path means nothing
 * and changes: each is searched for objects called {@code media} instead. One has the post, with
 * its {@code code}; others, with the same {@code id}, one more thing each of its {@code
 * text_post_app_info}: {@code self_thread}, the author's continuations, and {@code
 * containing_thread}, the posts above it. The replies ({@code direct_replies}), the author's
 * answers among them, and the posts Threads suggests ({@code relatedPosts}) are never looked at. A
 * post shows its {@code carousel_media}, or is one picture or video itself.
 */
@Component
class ThreadsReader implements SourceReader {

  private static final Pattern HOST = Pattern.compile("(www\\.)?threads\\.(com|net)");

  private static final Pattern POST = Pattern.compile("/@[^/]+/post/([^/]+)(/.*)?");

  /** Short forms, which redirect to the post's own. */
  private static final Pattern SHARED = Pattern.compile("/(t|share)/[^/]+(/.*)?");

  private static final Pattern LOGIN = Pattern.compile("/login(/.*)?");

  private static final String INFO = "text_post_app_info";

  private final ObjectMapper json;

  ThreadsReader(ObjectMapper json) {
    this.json = json;
  }

  @Override
  public boolean knows(URI address) {
    return isThreads(address)
        && (POST.matcher(address.getPath()).matches()
            || SHARED.matcher(address.getPath()).matches());
  }

  private static boolean isThreads(URI address) {
    return HOST.matcher(address.getHost().toLowerCase(Locale.ROOT)).matches();
  }

  @Override
  public Optional<KeptContent> read(URI address, PageFetch pages) throws NotReadException {
    FetchedPage page = pages.get(address);
    String path = page.address().getPath();
    Matcher post = POST.matcher(path);
    if (!isThreads(page.address()) || LOGIN.matcher(path).matches()) {
      throw NotReadException.refusal("led away from the post");
    }
    if (!post.matches()) {
      return Optional.empty(); // A shared account, say.
    }
    return Optional.of(content(post.group(1), media(page)));
  }

  /** Every {@code media} of the page's data that says something of a post. */
  private List<JsonNode> media(FetchedPage page) {
    List<JsonNode> media = new ArrayList<>();
    for (Element script : page.html().select("script[type=application/json]")) {
      String data = script.data();
      if (data.contains(INFO)) {
        try {
          media.addAll(json.readTree(data).findValues("media"));
        } catch (JsonProcessingException e) {
          // As if the block weren't there: what was needed of it is missed below.
        }
      }
    }
    return media;
  }

  private static KeptContent content(String code, List<JsonNode> media) throws NotReadException {
    JsonNode post =
        media.stream()
            .filter(node -> node.path("code").asText().equals(code))
            .findFirst()
            .orElseThrow(() -> NotReadException.refusal("a page without the post"));
    String author = author(post);
    if (author.isBlank()) {
      throw NotReadException.refusal("a post without its author");
    }
    List<PagePart> parts = new ArrayList<>();
    parts.add(part(post));
    Optional<JsonNode> continuations = posts(media, post, "self_thread");
    for (JsonNode edge : edges(continuations)) {
      JsonNode next = edge.path("node");
      if (author(next).equals(author)) {
        parts.add(part(next));
      }
    }
    boolean endReached =
        continuations.isPresent()
            && !continuations.get().path("page_info").path("has_next_page").asBoolean();
    List<JsonNode> above = edges(posts(media, post, "containing_thread"));
    boolean startReached =
        above.isEmpty() || !author(above.get(above.size() - 1).path("node")).equals(author);
    return new KeptContent(author, parts, !endReached || !startReached);
  }

  /** The list of posts called so that the page has with this post, if it has one. */
  private static Optional<JsonNode> posts(List<JsonNode> media, JsonNode post, String list) {
    return media.stream()
        .filter(node -> node.path("id").equals(post.path("id")))
        .map(node -> node.path(INFO).path(list).path("posts"))
        .filter(posts -> posts.path("edges").isArray())
        .findFirst();
  }

  private static List<JsonNode> edges(Optional<JsonNode> posts) {
    List<JsonNode> edges = new ArrayList<>();
    posts.ifPresent(found -> found.path("edges").forEach(edges::add));
    return edges;
  }

  private static PagePart part(JsonNode post) {
    List<PageMedia> media = new ArrayList<>();
    JsonNode carousel = post.path("carousel_media");
    if (!carousel.isEmpty()) {
      carousel.forEach(one -> media.add(media(one)));
    } else if (!post.path("video_versions").isEmpty()
        || !post.path("image_versions2").path("candidates").isEmpty()) {
      media.add(media(post));
    }
    return PagePart.post(text(post), media);
  }

  /**
   * A picture, or a video by its cover, in full: the page gives it in several sizes, and cut to a
   * square, which is never larger.
   */
  private static PageMedia media(JsonNode one) {
    long largest = 0;
    String address = null;
    for (JsonNode candidate : one.path("image_versions2").path("candidates")) {
      long pixels = candidate.path("width").asLong() * candidate.path("height").asLong();
      if (address == null || pixels > largest) {
        largest = pixels;
        address = candidate.path("url").asText();
      }
    }
    boolean video = !one.path("video_versions").isEmpty();
    return PageMedia.of(video ? KeptMedia.Kind.VIDEO : KeptMedia.Kind.PICTURE, address);
  }

  private static String author(JsonNode post) {
    return post.path("user").path("username").asText();
  }

  private static String text(JsonNode post) {
    return post.path("caption").path("text").asText();
  }
}
