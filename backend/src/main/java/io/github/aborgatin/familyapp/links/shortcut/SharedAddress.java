package io.github.aborgatin.familyapp.links.shortcut;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;

/**
 * The web address in what the iPhone's share sheet gives: the address itself, or a text with one
 * address in it («Смотри: https://…»), without the quotes and punctuation around it.
 */
final class SharedAddress {

  private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS;

  private static final Pattern ALONE = Pattern.compile("https?://\\S+", FLAGS);
  private static final Pattern IN_TEXT = Pattern.compile("https?://[^\\s<>\"«»“”]+", FLAGS);
  private static final String PUNCTUATION = ".,;:!?…'’*";

  private SharedAddress() {}

  /**
   * The address in {@code shared}. Without one, the text as it is, which the Link's own check
   * refuses ({@code link.address_invalid}); with several different ones, {@code
   * shortcut.several_addresses}.
   */
  @Nullable
  static String in(@Nullable String shared) {
    String text = FieldErrors.trimmed(shared);
    if (text == null || ALONE.matcher(text).matches()) {
      return text;
    }
    List<String> found =
        IN_TEXT
            .matcher(text)
            .results()
            .map(MatchResult::group)
            .map(SharedAddress::withoutPunctuation)
            .distinct()
            .toList();
    if (found.size() > 1) {
      throw new ApiException(HttpStatus.BAD_REQUEST, ShortcutMessages.SEVERAL_ADDRESSES);
    }
    return found.isEmpty() ? text : found.get(0);
  }

  /** Without what ends the sentence; a closing bracket stays when the address opens one. */
  private static String withoutPunctuation(String found) {
    int end = found.length();
    while (end > 0) {
      char last = found.charAt(end - 1);
      boolean closing =
          (last == ')' && unopened(found, end, '(', ')'))
              || (last == ']' && unopened(found, end, '[', ']'));
      if (!closing && PUNCTUATION.indexOf(last) < 0) {
        break;
      }
      end--;
    }
    return found.substring(0, end);
  }

  private static boolean unopened(String text, int end, char open, char close) {
    String part = text.substring(0, end);
    return part.chars().filter(c -> c == close).count()
        > part.chars().filter(c -> c == open).count();
  }
}
