package io.github.aborgatin.familyapp.ideas;

import io.github.aborgatin.familyapp.error.ApiException;
import org.springframework.http.HttpStatus;

/** The length limit of an Idea's texts and its comments' ({@code idea.too_long}). */
final class TextLimit {

  private TextLimit() {}

  /**
   * {@code text} when it is at most {@code max} characters (code points, as the Member sees them),
   * else {@code idea.too_long}.
   */
  static String within(String text, int max) {
    if (text.codePointCount(0, text.length()) > max) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "idea.too_long");
    }
    return text;
  }
}
