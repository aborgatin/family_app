package io.github.aborgatin.familyapp.links.preview;

import io.github.aborgatin.familyapp.links.SavedLink;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;

/**
 * The title and the description a Link takes from its page's title (spec #279 "Title, from any
 * page" and "Instagram"): a short title, and beside it the whole text when the title doesn't hold
 * it. Each is {@code null} when there is none.
 */
public record PageTexts(@Nullable String title, @Nullable String description) {

  static final PageTexts NOTHING = new PageTexts(null, null);

  /** The longest title taken from a page, «…» included; a Member's own may be longer. */
  private static final int MAX_TITLE = 60;

  /** Enough for the longest description, whatever of it is left out; the rest isn't looked at. */
  private static final int MAX_READ = 10_000;

  /** What a text can't have: control characters, halves of characters, turns of direction. */
  private static final Pattern UNPRINTABLE =
      Pattern.compile("[\\p{Cc}\\p{Cs}\\u202A-\\u202E\\u2066-\\u2069&&[^\\s]]");

  private static final Pattern LINE_BREAK = Pattern.compile("\\R");

  private static final Pattern SPACES = Pattern.compile("[\\s\\u00A0]+");

  /** A character as people see it, an emoji of several code points too. */
  private static final Pattern CHARACTER = Pattern.compile("\\X");

  /** What may follow a whole word: a space, or the signs before one. */
  private static final Pattern WORD_END = Pattern.compile("[\\p{P}&&[^#@]]*(\\s|\\z)");

  /** What «…» takes the place of at the end of a cut text. */
  private static final Pattern LOOSE_END = Pattern.compile("[\\s,;:.…–—-]+$");

  private static final Pattern INSTAGRAM =
      Pattern.compile("(.+\\.)?(instagram\\.com|instagr\\.am)");

  private static final Pattern VIDEO_PATH = Pattern.compile(".*/(reels?|tv)/.*");

  /**
   * {@code <author> в Instagram : "<text>"}, or in English {@code <author> on Instagram: "<text>"};
   * no text for a post without one, no closing quote when the title was cut. «•» is in the title of
   * an account's own page, which is no post.
   */
  private static final Pattern POST =
      Pattern.compile(
          "\\s*(?<author>[^\\n•]*?[^\\s•])\\s+(?:в|on)\\s+Instagram\\s*(?::\\s*\"(?<text>.*))?",
          Pattern.DOTALL);

  /** A line that only parts others: blank, or the dots and dashes people put for one. */
  private static final Pattern BLANK = Pattern.compile("[\\s\\u00A0\\p{Cf}\\u2800.…·•_*~=–—-]*");

  /** What a hashtag is made of after its sign. */
  private static final String TAG =
      "[\\p{L}\\p{M}\\p{N}_\\p{IsExtended_Pictographic}\\p{IsEmoji_Modifier}\\x{1F1E6}-\\x{1F1FF}"
          + "\\u200D]";

  /** Hashtags written together; «#1» is a number and the sign in «C#» no hashtag. */
  private static final String TAGS =
      "(?<!" + TAG + ")(?:#(?!\\p{N}++(?!" + TAG + "))" + TAG + "++)++";

  private static final Pattern HASHTAGS = Pattern.compile(TAGS);

  private static final Pattern HASHTAG_LINE =
      Pattern.compile("[\\s\\p{P}|&&[^#@]]*+(?:" + TAGS + "[\\s\\p{P}|&&[^#@]]*+)++");

  private static final Pattern LAST_HASHTAGS = Pattern.compile("(?:" + TAGS + "[\\s,;·•|]*+)++$");

  /**
   * What a Link with this address takes from {@code pageTitle}: as the page gives it, with its line
   * breaks, or as it was stored, on one line and maybe cut. The same texts always give the same.
   */
  public static PageTexts of(String address, @Nullable String pageTitle) {
    if (pageTitle == null) {
      return NOTHING;
    }
    String read = printable(first(pageTitle, MAX_READ));
    if (isInstagram(address)) {
      Matcher post = POST.matcher(read);
      if (post.matches()) {
        return ofPost(address, oneLine(post.group("author")), post.group("text"));
      }
    }
    String whole = oneLine(read);
    if (whole.isEmpty()) {
      return NOTHING;
    }
    String title = cut(whole, MAX_TITLE);
    return new PageTexts(title, title.equals(whole) ? null : cut(whole, SavedLink.MAX_DESCRIPTION));
  }

  private static PageTexts ofPost(String address, String author, @Nullable String quoted) {
    List<String> lines = quoted == null ? List.of() : linesWithoutHashtags(quoted);
    List<String> worded = lines.stream().filter(line -> !isBlank(line)).toList();
    if (worded.isEmpty()) {
      String kind = isVideo(address) ? "Видео от " : "Публикация от ";
      return new PageTexts(cut(kind + author, MAX_TITLE), null);
    }
    String first = worded.get(0);
    String title = worded.size() > 1 ? cutBeforeMore(first, MAX_TITLE) : cut(first, MAX_TITLE);
    String description =
        title.equals(first) && worded.size() == 1
            ? "Автор: " + author
            : author + ": " + whole(lines);
    return new PageTexts(title, cut(description, SavedLink.MAX_DESCRIPTION));
  }

  private static List<String> linesWithoutHashtags(String quoted) {
    String text = quoted.strip();
    if (text.endsWith("\"")) {
      text = text.substring(0, text.length() - 1);
    }
    List<String> lines =
        LINE_BREAK
            .splitAsStream(text)
            .map(PageTexts::oneLine)
            .filter(line -> !HASHTAG_LINE.matcher(line).matches())
            .collect(Collectors.toList());
    while (!lines.isEmpty() && isBlank(lines.get(lines.size() - 1))) {
      lines.remove(lines.size() - 1);
    }
    if (!lines.isEmpty()) {
      int last = lines.size() - 1;
      lines.set(last, LAST_HASHTAGS.matcher(lines.get(last)).replaceFirst("").strip());
    }
    lines.replaceAll(PageTexts::withoutSigns);
    return lines;
  }

  /** «Берём #кофе#молоко» as «Берём кофе молоко». */
  private static String withoutSigns(String line) {
    return HASHTAGS
        .matcher(line)
        .replaceAll(tags -> Matcher.quoteReplacement(tags.group().substring(1).replace('#', ' ')));
  }

  /** The lines as one text; where lines of hashtags went, one empty line at most. */
  private static String whole(List<String> lines) {
    return String.join("\n", lines).strip().replaceAll("\n{3,}", "\n\n");
  }

  /** The text, or when it is longer than {@code max} as much of it as fits, with «…». */
  private static String cut(String text, int max) {
    return length(text) <= max ? text : cutBeforeMore(text, max);
  }

  /**
   * The text with «…», at most {@code max} long: cut after a whole word, or inside one that is
   * longer than that by itself, never inside an emoji.
   */
  private static String cutBeforeMore(String text, int max) {
    int end = 0;
    int room = max - 1;
    Matcher character = CHARACTER.matcher(text);
    while (character.find() && (room -= length(character.group())) >= 0) {
      end = character.end();
    }
    if (end == 0) {
      end = text.offsetByCodePoints(0, max - 1);
    }
    String start = text.substring(0, end);
    if (!WORD_END.matcher(text).region(end, text.length()).lookingAt()) {
      int word = lastSpace(start);
      start = word > 0 ? start.substring(0, word) : start;
    }
    String tidy = LOOSE_END.matcher(start).replaceFirst("");
    return (tidy.isEmpty() ? start : tidy) + "…";
  }

  private static int lastSpace(String text) {
    int i = text.length() - 1;
    while (i >= 0 && !Character.isWhitespace(text.charAt(i))) {
      i--;
    }
    return i;
  }

  private static String first(String text, int max) {
    return length(text) <= max ? text : text.substring(0, text.offsetByCodePoints(0, max));
  }

  private static int length(String text) {
    return text.codePointCount(0, text.length());
  }

  private static String printable(String text) {
    return UNPRINTABLE.matcher(text).replaceAll("");
  }

  /** The text cleaned and on one line, whole; {@code null} when nothing of it is left. */
  @Nullable
  static String line(@Nullable String text) {
    String line = text == null ? "" : oneLine(printable(text));
    return line.isEmpty() ? null : line;
  }

  private static String oneLine(String text) {
    return SPACES.matcher(text).replaceAll(" ").strip();
  }

  private static boolean isBlank(String line) {
    return BLANK.matcher(line).matches();
  }

  private static boolean isInstagram(String address) {
    return WebAddress.of(address)
        .filter(uri -> INSTAGRAM.matcher(uri.getHost()).matches())
        .isPresent();
  }

  private static boolean isVideo(String address) {
    return WebAddress.of(address)
        .filter(uri -> VIDEO_PATH.matcher(uri.getPath() + "/").matches())
        .isPresent();
  }
}
