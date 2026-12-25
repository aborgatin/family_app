package io.github.aborgatin.familyapp.links.preview;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.links.SavedLink;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;

/**
 * The title and the description a Link takes from its page's title (spec #279 "Title, from any
 * page" and "Instagram"): a short title, and beside it the whole text when the title doesn't hold
 * it. Each is {@code null} when there is none. A Link's row on the web finds the title in the
 * description again ({@code descriptionLine.ts}), so both keep to {@code
 * web/src/shared/cases/pageTexts.json}.
 */
public record PageTexts(@Nullable String title, @Nullable String description) {

  public static final PageTexts NOTHING = new PageTexts(null, null);

  /**
   * The texts made of a page's title; {@code post}: it names a post of Instagram's, {@code
   * postWithText}: with words of it. Without them it may be no post at all: «Войдите в Instagram»
   * reads like one of «Войдите».
   */
  public record ReadTitle(PageTexts texts, boolean post, boolean postWithText) {

    public static final ReadTitle NOTHING = new ReadTitle(PageTexts.NOTHING, false, false);

    /**
     * Whether this is a post that would be lost if {@code other}, a login page's say, replaced it.
     */
    public boolean isPostLostTo(ReadTitle other) {
      return post
          && other.texts.title() != null
          && !other.postWithText
          && !other.texts.equals(texts);
    }
  }

  /** The longest title taken from a page, «…» included; a Member's own may be longer. */
  private static final int MAX_TITLE = 60;

  /** Enough for the longest description, whatever of it is left out; the rest isn't looked at. */
  private static final int MAX_READ = 10_000;

  /**
   * What a text can't have: control characters, halves of characters, turns of direction, and what
   * takes no place (not the joiner inside an emoji).
   */
  private static final Pattern UNPRINTABLE =
      Pattern.compile(
          "[\\p{Cc}\\p{Cs}\\u00AD\\u200B\\u200E\\u200F\\u202A-\\u202E\\u2060-\\u2069\\uFEFF"
              + "&&[^\\s]]");

  private static final Pattern LINE_BREAK = Pattern.compile("\\R");

  private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}\\u2800]+");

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
   * {@code <account> в Instagram : "<text>"}, or in English {@code <account> on Instagram:
   * "<text>"}; no text for a post without one, no closing quote when the title was cut.
   */
  private static final Pattern POST =
      Pattern.compile(
          "\\s*(?<account>[^\\n]*?\\S)[\\s\\p{Z}]+(?:в|on)[\\s\\p{Z}]+Instagram[\\s\\p{Z}]*"
              + "(?::[\\s\\p{Z}]*(?<quoted>[\"“«].*))?",
          Pattern.DOTALL);

  /** Each opening quote with its closing one after it. */
  private static final String QUOTES = "\"\"“”«»";

  /** What is in the title of an account's own page, which is no post. */
  private static final String PROFILE_DOT = "•";

  /** What makes a line one to call a post by; a line of emoji or signs only is not. */
  private static final Pattern WORDS = Pattern.compile("[\\p{L}\\p{N}]");

  /** A line that only parts others: blank, or the dots and dashes people put for one. */
  private static final Pattern BLANK = Pattern.compile("[\\s\\u00A0\\p{Cf}\\u2800.…·•_*~=–—-]*");

  /** What emoji are made of, inside the brackets of a pattern. */
  private static final String EMOJI =
      "\\p{IsExtended_Pictographic}\\p{IsEmoji_Modifier}\\x{1F1E6}-\\x{1F1FF}\\uFE0F\\u200D";

  /** What a hashtag is made of after its sign. */
  private static final String TAG = "[\\p{L}\\p{M}\\p{N}_" + EMOJI + "]";

  /** Hashtags written together; «#1» is a number, «#️⃣» an emoji, the sign in «C#» no hashtag. */
  private static final String TAGS =
      "(?<!" + TAG + ")(?:#++(?!\\p{N}++(?!" + TAG + ")|\\uFE0F?\\u20E3)" + TAG + "++)++";

  /** What may stand around the hashtags of a line of only them: signs and emoji. */
  private static final String BESIDE_TAGS = "[\\s\\p{P}\\p{S}\\p{Cf}\\uFE0F&&[^#@]]*+";

  private static final Pattern HASHTAGS = Pattern.compile(TAGS);

  private static final Pattern HASHTAG_LINE =
      Pattern.compile(BESIDE_TAGS + "(?:" + TAGS + BESIDE_TAGS + ")++");

  /**
   * The hashtags a line ends with, the signs that led to them and the emoji after: «: #кофе ☕»;
   * also the sign alone, of one that was cut off in a stored title.
   */
  private static final Pattern LAST_HASHTAGS =
      Pattern.compile("[\\s,;:·•|–—-]*+(?:" + TAGS + "[\\s,;·•|" + EMOJI + "]*+)++#*+$|\\s++#++$");

  /**
   * What a Link with this address takes from {@code pageTitle}: as the page gives it, with its line
   * breaks, or as it was stored, on one line and maybe cut. The same texts always give the same.
   */
  public static PageTexts of(String address, @Nullable String pageTitle) {
    return read(address, pageTitle).texts();
  }

  /** As {@link #of}, with what the redo of a saved Link has to know of the title. */
  public static ReadTitle read(String address, @Nullable String pageTitle) {
    if (pageTitle == null) {
      return ReadTitle.NOTHING;
    }
    return post(address, pageTitle)
        .map(post -> new ReadTitle(ofPost(post), true, !post.worded().isEmpty()))
        .orElseGet(() -> new ReadTitle(ofAnyPage(pageTitle), false, false));
  }

  private static PageTexts ofAnyPage(String pageTitle) {
    String whole = oneLine(readable(pageTitle));
    if (whole.isEmpty()) {
      return NOTHING;
    }
    String title = cut(whole, MAX_TITLE);
    return new PageTexts(title, title.equals(whole) ? null : cut(whole, SavedLink.MAX_DESCRIPTION));
  }

  /** Whether the address is Instagram's, whose title is a post's whole text. */
  public static boolean isInstagram(String address) {
    return instagram(address).isPresent();
  }

  private static Optional<URI> instagram(String address) {
    return WebAddress.of(address).filter(uri -> INSTAGRAM.matcher(uri.getHost()).matches());
  }

  /** What a post's page title says: whose it is, and its text's lines, without their hashtags. */
  private record Post(URI address, String account, List<String> lines) {

    /** The lines that aren't blank; none for a post without text or with only hashtags. */
    List<String> worded() {
      return lines.stream().filter(line -> !isBlank(line)).toList();
    }
  }

  private static Optional<Post> post(String address, String pageTitle) {
    Optional<URI> instagram = instagram(address);
    if (instagram.isEmpty()) {
      return Optional.empty();
    }
    Matcher post = POST.matcher(readable(pageTitle));
    if (!post.matches()) {
      return Optional.empty();
    }
    String account = oneLine(post.group("account"));
    String quoted = post.group("quoted");
    return quoted == null && account.contains(PROFILE_DOT)
        ? Optional.empty()
        : Optional.of(
            new Post(
                instagram.get(),
                account,
                quoted == null ? List.of() : linesWithoutHashtags(quoted)));
  }

  private static PageTexts ofPost(Post post) {
    String account = post.account();
    List<String> worded = post.worded();
    if (worded.isEmpty()) {
      String kind = isVideo(post.address()) ? "Видео от " : "Публикация от ";
      return new PageTexts(cut(kind + account, MAX_TITLE), null);
    }
    String name =
        worded.stream()
            .filter(line -> WORDS.matcher(line).find())
            .findFirst()
            .orElse(worded.get(0));
    boolean more = worded.indexOf(name) < worded.size() - 1;
    String title = more ? cutBeforeMore(name, MAX_TITLE) : cut(name, MAX_TITLE);
    String description =
        title.equals(name) && worded.size() == 1
            ? "Автор: " + account
            : account + ": " + whole(post.lines());
    return new PageTexts(title, cut(description, SavedLink.MAX_DESCRIPTION));
  }

  private static List<String> linesWithoutHashtags(String quoted) {
    String text = quoted.substring(1).strip();
    char closing = QUOTES.charAt(QUOTES.indexOf(quoted.charAt(0)) + 1);
    if (text.endsWith(String.valueOf(closing))) {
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
        .replaceAll(tags -> Matcher.quoteReplacement(tags.group().replaceAll("#+", " ").strip()));
  }

  /** The lines as one text; where lines of hashtags went, one empty line at most. */
  private static String whole(List<String> lines) {
    return String.join("\n", lines).strip().replaceAll("\n{3,}", "\n\n");
  }

  /** The text, or when it is longer than {@code max} as much of it as fits, with «…». */
  private static String cut(String text, int max) {
    return FieldErrors.fits(text, max) ? text : cutBeforeMore(text, max);
  }

  /**
   * The text with «…», at most {@code max} long: cut after a whole word, or inside one that is
   * longer than that by itself, never inside an emoji.
   */
  private static String cutBeforeMore(String text, int max) {
    int end = 0;
    int room = max - 1;
    Matcher character = CHARACTER.matcher(text);
    while (character.find() && (room -= FieldErrors.length(character.group())) >= 0) {
      end = character.end();
    }
    if (end == 0) {
      end = FieldErrors.start(text, max - 1).length();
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

  /** As much of the page's title as is looked at, without what a text can't have. */
  private static String readable(String pageTitle) {
    return printable(FieldErrors.start(pageTitle, MAX_READ));
  }

  /**
   * The text without what one can't have: control characters, and those that turn its direction.
   */
  public static String printable(String text) {
    return UNPRINTABLE.matcher(text).replaceAll("");
  }

  /** The text cleaned and on one line, whole; {@code null} when nothing of it is left. */
  @Nullable
  public static String line(@Nullable String text) {
    String line = text == null ? "" : oneLine(printable(text));
    return line.isEmpty() ? null : line;
  }

  private static String oneLine(String text) {
    return SPACES.matcher(text).replaceAll(" ").strip();
  }

  private static boolean isBlank(String line) {
    return BLANK.matcher(line).matches();
  }

  private static boolean isVideo(URI address) {
    return VIDEO_PATH.matcher(address.getPath() + "/").matches();
  }
}
