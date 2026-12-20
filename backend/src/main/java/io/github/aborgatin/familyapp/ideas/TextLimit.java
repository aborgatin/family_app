package io.github.aborgatin.familyapp.ideas;

import io.github.aborgatin.familyapp.error.ApiException;
import org.springframework.http.HttpStatus;

/**
 * The length of an Idea's texts and its comments', in characters as the Member sees them (code
 * points, so an emoji is one): the limit a push checks ({@code idea.too_long}) and, public, the
 * measure {@code notifications} cuts a comment's push text by.
 */
public final class TextLimit {

  private TextLimit() {}

  /** Whether {@code text} is at most {@code max} characters (code points). */
  public static boolean fits(String text, int max) {
    return text.codePointCount(0, text.length()) <= max;
  }

  /** {@code text} when it {@link #fits}, else {@code idea.too_long}. */
  static String within(String text, int max) {
    if (!fits(text, max)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "idea.too_long");
    }
    return text;
  }
}
