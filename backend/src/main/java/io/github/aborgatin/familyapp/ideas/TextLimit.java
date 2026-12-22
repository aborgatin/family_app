package io.github.aborgatin.familyapp.ideas;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import org.springframework.http.HttpStatus;

/**
 * The length of an Idea's texts and its comments', measured by {@link FieldErrors#fits}: the limit
 * a push checks ({@code idea.too_long}).
 */
final class TextLimit {

  private TextLimit() {}

  /** {@code text} when it fits, else {@code idea.too_long}. */
  static String within(String text, int max) {
    if (!FieldErrors.fits(text, max)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "idea.too_long");
    }
    return text;
  }
}
