package io.github.aborgatin.familyapp.links.page;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.links.page.Sources.Reading.Found;
import io.github.aborgatin.familyapp.links.preview.PageFetch;
import io.github.aborgatin.familyapp.links.preview.PageFetch.FetchedPage;
import io.github.aborgatin.familyapp.links.preview.PageFetch.NotReadException;
import io.github.aborgatin.familyapp.links.preview.PageFetch.Reason;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jsoup.nodes.Element;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * Threads. A post's page carries its data in blocks of JSON, deep in nodes whose path means nothing
 * and changes: each is searched for objects called {@code media} instead. One has the post, with
 * its {@code code}; others, with the same {@code id}, one more thing each of its {@code
 * text_post_app_info}: {@code self_thread}, the author's continuations, and {@code
 * containing_thread}, the posts above it. The replies ({@code direct_replies}), the author's
 * answers among them, and the posts Threads suggests ({@code relatedPosts}) are never looked at. A
 * post shows its {@code carousel_media}, or is one picture or video itself.
 *
 * <p>A page has at most 15 of the posts above its own and doesn't say that there are more; only a
 * thread's first post is no reply. So a post from the middle is read by going up, from the earliest
 * post known to its page, until one has nothing of its author's above it.
 */
@Component
class ThreadsReader implements SourceReader {

  private static final Pattern HOST = Pattern.compile("(www\\.)?threads\\.(com|net)");

  private static final Pattern POST = Pattern.compile("/@[^/]+/post/([^/]+)(/.*)?");

  /** Short forms, which redirect to the post's own. */
  private static final Pattern SHARED = Pattern.compile("/(t|share)/[^/]+(/.*)?");

  /** The most posts above its own that a page has. */
  private static final int MAX_ABOVE = 15;

  /** From the last of as many posts as are kept up to the page of the first. */
  private static final int MAX_STEPS_UP = Math.ceilDiv(KeptContent.MAX_POSTS - 1, MAX_ABOVE);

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

  /** Of any address there: the Downloader doesn't know the site. */
  @Override
  public boolean givesVideos(URI address) {
    return isThreads(address);
  }

  private static boolean isThreads(URI address) {
    return HOST.matcher(address.getHost().toLowerCase(Locale.ROOT)).matches();
  }

  @Override
  public Optional<Found> read(URI address, PageFetch pages) throws NotReadException {
    Optional<PostPage> saved = open(address, pages);
    return saved.isEmpty() ? Optional.empty() : Optional.of(wholeThread(saved.get(), pages));
  }

  /** The page of the post at the address; empty when it leads to something else of Threads. */
  private Optional<PostPage> open(URI address, PageFetch pages) throws NotReadException {
    FetchedPage page = pages.get(address);
    String path = page.address().getPath();
    Matcher post = POST.matcher(path);
    if (!isThreads(page.address())) {
      throw NotReadException.refusal("led away from the post");
    }
    if (!post.matches()) {
      return Optional.empty(); // A shared account, say.
    }
    return Optional.of(postPage(post.group(1), media(page)));
  }

  /**
   * The thread the post is in, as its first post's page has it. When that page isn't got, or leaves
   * out the saved post or the end: what the pages on the way there had, and what stopped it there.
   */
  private Found wholeThread(PostPage saved, PageFetch pages) {
    List<JsonNode> found = joined(saved.above(), saved.thread());
    PostPage highest = saved;
    Reason stopped = null;
    for (int step = 0; step < MAX_STEPS_UP && !highest.above().isEmpty(); step++) {
      Optional<PostPage> next;
      try {
        next = pageOf(found.get(0), saved.author(), pages);
      } catch (NotReadException e) {
        stopped = e.reason();
        break;
      }
      if (next.isEmpty()) {
        break;
      }
      highest = next.get();
      if (highest.above().isEmpty() && highest.endKnown() && highest.has(saved.code())) {
        return new Found(
            content(highest.author(), highest.thread(), highest.startKnown(), highest.endKnown()),
            null);
      }
      found = joined(highest.above(), found);
    }
    KeptContent content = content(saved.author(), found, highest.startKnown(), saved.endKnown());
    // A page that fails when nothing is missing is no loss.
    return new Found(content, content.incomplete() ? stopped : null);
  }

  /** The page of a post another page named; empty when it is no longer that author's post. */
  private Optional<PostPage> pageOf(JsonNode post, String author, PageFetch pages)
      throws NotReadException {
    Optional<URI> address =
        PageFetch.address("https://www.threads.com/@" + author + "/post/" + codeOf(post));
    return address.isPresent() && knows(address.get())
        ? open(address.get(), pages).filter(page -> page.author().equals(author))
        : Optional.empty();
  }

  private static List<JsonNode> joined(List<JsonNode> above, List<JsonNode> below) {
    return Stream.concat(above.stream(), below.stream()).toList();
  }

  private static KeptContent content(
      String author, List<JsonNode> posts, boolean startKnown, boolean endKnown) {
    List<PagePart> parts = posts.stream().map(ThreadsReader::part).toList();
    return new KeptContent(author, parts, !startKnown || !endKnown);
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

  /**
   * What the page of a post has of its author's thread.
   *
   * @param above the author's posts right above it, the earliest first
   * @param thread the post and its continuations
   * @param startKnown nothing of the author's is above those
   * @param endKnown nothing comes after them
   */
  private record PostPage(
      String code,
      String author,
      List<JsonNode> above,
      List<JsonNode> thread,
      boolean startKnown,
      boolean endKnown) {

    boolean has(String code) {
      return thread.stream().anyMatch(post -> codeOf(post).equals(code));
    }
  }

  private static PostPage postPage(String code, List<JsonNode> media) throws NotReadException {
    JsonNode post =
        media.stream()
            .filter(node -> codeOf(node).equals(code))
            .findFirst()
            .orElseThrow(() -> NotReadException.refusal("a page without the post"));
    String author = author(post);
    if (author.isBlank()) {
      throw NotReadException.refusal("a post without its author");
    }
    List<JsonNode> thread = new ArrayList<>(List.of(post));
    Optional<JsonNode> continuations = posts(media, post, "self_thread");
    nodes(continuations).stream().filter(next -> author(next).equals(author)).forEach(thread::add);
    boolean endKnown =
        continuations.isPresent()
            && !continuations.get().path("page_info").path("has_next_page").asBoolean();

    List<JsonNode> allAbove = nodes(posts(media, post, "containing_thread"));
    int start = allAbove.size();
    while (start > 0 && author(allAbove.get(start - 1)).equals(author)) {
      start--;
    }
    List<JsonNode> above = allAbove.subList(start, allAbove.size());
    JsonNode earliest = above.isEmpty() ? post : above.get(0);
    boolean startKnown = start > 0 || !earliest.path(INFO).path("is_reply").asBoolean(true);
    return new PostPage(code, author, above, thread, startKnown, endKnown);
  }

  /** The list of posts called so that the page has with this post, if it has one. */
  private static Optional<JsonNode> posts(List<JsonNode> media, JsonNode post, String list) {
    return media.stream()
        .filter(node -> node.path("id").equals(post.path("id")))
        .map(node -> node.path(INFO).path(list).path("posts"))
        .filter(posts -> posts.path("edges").isArray())
        .findFirst();
  }

  private static List<JsonNode> nodes(Optional<JsonNode> posts) {
    List<JsonNode> nodes = new ArrayList<>();
    posts.ifPresent(found -> found.path("edges").forEach(edge -> nodes.add(edge.path("node"))));
    return nodes;
  }

  private static String codeOf(JsonNode post) {
    return post.path("code").asText();
  }

  private static PagePart part(JsonNode post) {
    List<PageMedia> media = new ArrayList<>();
    JsonNode carousel = post.path("carousel_media");
    if (!carousel.isEmpty()) {
      carousel.forEach(one -> media.add(media(one, codeOf(post) + "/" + media.size())));
    } else if (!post.path("video_versions").isEmpty()
        || !post.path("image_versions2").path("candidates").isEmpty()) {
      media.add(media(post, codeOf(post) + "/0"));
    }
    return PagePart.post(text(post), media);
  }

  /**
   * A picture, or a video with its cover, in full: the page gives a picture in several sizes, and
   * cut to a square, which is never larger. {@code place}: of it in the thread, always the same.
   */
  private static PageMedia media(JsonNode one, String place) {
    String picture = largest(one.path("image_versions2").path("candidates"));
    JsonNode videos = one.path("video_versions");
    return videos.isEmpty()
        ? PageMedia.of(KeptMedia.Kind.PICTURE, picture)
        : PageMedia.video(picture, place, largest(videos));
  }

  @Nullable
  private static String largest(JsonNode versions) {
    long largest = 0;
    String address = null;
    for (JsonNode candidate : versions) {
      long pixels = candidate.path("width").asLong() * candidate.path("height").asLong();
      if (address == null || pixels > largest) {
        largest = pixels;
        address = candidate.path("url").asText();
      }
    }
    return address;
  }

  private static String author(JsonNode post) {
    return post.path("user").path("username").asText();
  }

  private static String text(JsonNode post) {
    return post.path("caption").path("text").asText();
  }
}
