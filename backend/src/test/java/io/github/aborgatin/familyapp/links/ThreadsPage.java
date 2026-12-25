package io.github.aborgatin.familyapp.links;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * A made-up page of a Threads post (spec #305), of the shape the real ones have as far as the app
 * reads them: the post in one block of JSON, what belongs to it in others, each deep in nodes
 * without a meaning. Ids and codes are made of the posts' numbers.
 */
final class ThreadsPage {

  static final String SITE = "https://www.threads.com";

  /** As a post of text alone has them. */
  private static final String NO_MEDIA =
      "\"media_type\":19,\"carousel_media\":null,\"video_versions\":null,"
          + "\"image_versions2\":{\"candidates\":[]}";

  /** The site's own file of a video whose test doesn't care for it; nothing answers there. */
  private static final String NO_FILE = "http://video.example/none.mp4?e=1";

  private final String account;
  private final int first;
  private final List<String> thread;
  private final List<String> blocks = new ArrayList<>();
  private final List<String> joined = new ArrayList<>();

  /** What the account's posts show, by the posts' numbers. */
  private final Map<Integer, List<String>> shown = new HashMap<>();

  private boolean more;
  private boolean reply;
  private boolean continued = true;

  /** The texts of the account's posts right above the page's own, the earliest first. */
  private List<String> above = List.of();

  /** Whose posts are above those, the first of them first. */
  private List<String> accountsAbove = List.of();

  private ThreadsPage(String account, int first, List<String> thread) {
    this.account = account;
    this.first = first;
    this.thread = thread;
  }

  /** The page of the account's post 1, with these texts: the post's, then its continuations'. */
  static ThreadsPage of(String account, String... thread) {
    return new ThreadsPage(account, 1, List.of(thread));
  }

  /** The page of the account's post of this number, the first of its thread. */
  static ThreadsPage at(String account, int number, String text) {
    return new ThreadsPage(account, number, List.of(text));
  }

  /** The page of this post of a thread that begins with post 1: at most 15 posts above it. */
  static ThreadsPage within(String account, int number, String... thread) {
    List<String> texts = List.of(thread);
    ThreadsPage page = new ThreadsPage(account, number, texts.subList(number - 1, texts.size()));
    page.above = texts.subList(Math.max(0, number - 16), number - 1);
    return page;
  }

  /** The same page with a post of each of these accounts over it all, the start of it first. */
  ThreadsPage under(String... accounts) {
    accountsAbove = List.of(accounts);
    return this;
  }

  /** The page's post answers another, and the page doesn't say which. */
  ThreadsPage withoutThoseAbove() {
    above = List.of();
    accountsAbove = List.of();
    reply = true;
    return this;
  }

  /** Somebody's reply to the post, and the author's answer to it. */
  ThreadsPage reply(String account, String text, String answer) {
    blocks.add(
        media(
            "\"direct_replies\":{\"edges\":[{\"node\":{\"posts\":"
                + posts(
                    List.of(post(account, 801, text, true), post(this.account, 802, answer, true)),
                    false)
                + "}}]}"));
    return this;
  }

  /** Somebody else's post among the author's continuations. */
  ThreadsPage joined(String account, String text) {
    joined.add(post(account, 701, text, true));
    return this;
  }

  /** The thread goes on, says the page, beyond what it gives. */
  ThreadsPage more() {
    more = true;
    return this;
  }

  /** The page says nothing of continuations. */
  ThreadsPage withoutContinuations() {
    continued = false;
    return this;
  }

  /** Another post, which Threads suggests. */
  ThreadsPage suggests(String account, String text) {
    blocks.add(block("\"relatedPosts\":[{\"media\":" + post(account, 901, text, false) + "}]"));
    return this;
  }

  /** The account's post of this number shows these, {@link #picture}s and {@link #video}s. */
  ThreadsPage shows(int number, String... media) {
    shown.put(number, List.of(media));
    return this;
  }

  /**
   * A picture, at this address in full. The site offers smaller ones too, and one cut to a square,
   * at addresses that go on after it.
   */
  static String picture(String address) {
    return "\"media_type\":1,\"video_versions\":null," + candidates(address);
  }

  /** A video, with a cover at this address. */
  static String video(String cover) {
    return video(cover, NO_FILE);
  }

  /** A video, with a cover and its file at these addresses. */
  static String video(String cover, String file) {
    return versions(file) + candidates(cover);
  }

  /** The site offers a video more than once, so far at one and the same address. */
  private static String versions(String file) {
    String version = "{\"type\":%d,\"width\":720,\"height\":1280,\"url\":\"" + file + "\"}";
    return "\"media_type\":2,\"video_versions\":["
        + version.formatted(101)
        + ","
        + version.formatted(102)
        + "],";
  }

  /** A video without a cover. */
  static String videoAlone() {
    return versions(NO_FILE) + "\"image_versions2\":{\"candidates\":[]}";
  }

  private static String candidates(String address) {
    return "\"image_versions2\":{\"candidates\":["
        + "{\"width\":1200,\"height\":800,\"url\":\"%1$s\"},".formatted(address)
        + "{\"width\":600,\"height\":400,\"url\":\"%1$s&s=600\"},".formatted(address)
        + "{\"width\":800,\"height\":800,\"url\":\"%1$s&c=800\"}]}".formatted(address);
  }

  static String address(String account, int number) {
    return SITE + "/@" + account + "/post/" + code(number);
  }

  String html() {
    List<String> all = new ArrayList<>(blocks);
    List<String> allAbove = allAbove();
    all.add(block("\"media\":" + own(first, thread.get(0), reply || !allAbove.isEmpty())));
    List<String> rest = new ArrayList<>();
    for (int i = 1; i < thread.size(); i++) {
      rest.add(own(first + i, thread.get(i), true));
    }
    rest.addAll(joined);
    if (continued) {
      all.add(media("\"self_thread\":{\"posts\":" + posts(rest, more) + "}"));
    }
    all.add(media("\"containing_thread\":{\"posts\":" + posts(allAbove, false) + "}"));
    return "<html><head><title>Threads</title></head><body>"
        + "<script type=\"application/json\" data-sjs>{\"require\":[[\"nothing\",null]]}</script>"
        + all.stream()
            .map(json -> "<script type=\"application/json\" data-sjs>" + json + "</script>")
            .collect(Collectors.joining("\n"))
        + "</body></html>";
  }

  /** The posts above the page's own, as its data has them, the earliest first. */
  private List<String> allAbove() {
    Stream<String> others =
        IntStream.range(0, accountsAbove.size())
            .mapToObj(i -> post(accountsAbove.get(i), 601 + i, "Пост выше", i > 0));
    int earliest = first - above.size();
    Stream<String> owns =
        IntStream.range(0, above.size())
            .mapToObj(i -> own(earliest + i, above.get(i), earliest + i > 1));
    return Stream.concat(others, owns).toList();
  }

  /** What another block says of the page's own post: only its id and this. */
  private String media(String info) {
    return block("\"media\":{\"id\":\"" + id(first) + "\",\"text_post_app_info\":{" + info + "}}");
  }

  private static String block(String data) {
    return "{\"require\":[[\"s\",\"h\",null,[{\"__bbox\":{\"require\":[[\"r\",\"n\",[],[\"k\","
        + "{\"__bbox\":{\"result\":{\"data\":{"
        + data
        + "}}}}]]]}}]]]}";
  }

  private static String posts(List<String> posts, boolean more) {
    return "{\"edges\":["
        + posts.stream().map(post -> "{\"node\":" + post + "}").collect(Collectors.joining(","))
        + "],\"page_info\":{\"end_cursor\":null,\"has_next_page\":"
        + more
        + "}}";
  }

  private String own(int number, String text, boolean reply) {
    List<String> media = shown.getOrDefault(number, List.of());
    return post(
        account,
        number,
        text,
        reply,
        switch (media.size()) {
          case 0 -> NO_MEDIA;
          case 1 -> media.get(0);
          default ->
              "\"media_type\":8,\"video_versions\":null,"
                  + candidates("https://covers.example/first.jpg?")
                  + ",\"carousel_media\":["
                  + media.stream().map(one -> "{" + one + "}").collect(Collectors.joining(","))
                  + "]";
        });
  }

  private static String post(String account, int number, String text, boolean reply) {
    return post(account, number, text, reply, NO_MEDIA);
  }

  private static String post(String account, int number, String text, boolean reply, String media) {
    return "{\"id\":\"%s\",\"code\":\"%s\",\"user\":{\"username\":\"%s\"},\"caption\":%s,\"text_post_app_info\":{\"is_reply\":%s},%s}"
        .formatted(
            id(number),
            code(number),
            account,
            text.isEmpty() ? "null" : "{\"text\":\"" + escaped(text) + "\"}",
            reply,
            media);
  }

  private static String id(int number) {
    return number + "_7";
  }

  static String code(int number) {
    return "Dpost" + number + "-_";
  }

  /** As a site writes it into a page: a tag in it can't end the script. */
  private static String escaped(String text) {
    return text.replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\u0000", "\\u0000")
        .replace("<", "\\u003C");
  }
}
