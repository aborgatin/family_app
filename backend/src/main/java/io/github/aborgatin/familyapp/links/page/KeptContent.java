package io.github.aborgatin.familyapp.links.page;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.links.preview.PageTexts;
import java.util.ArrayList;
import java.util.List;

/**
 * What a page says, in the one form of every source (spec #305): who wrote it and its parts in
 * order.
 *
 * @param incomplete the page has more than this: over the limits, or beyond what could be read
 */
public record KeptContent(String author, List<KeptPart> parts, boolean incomplete) {

  private static final int MAX_POSTS = 100;

  /** Of all the parts together, as {@link FieldErrors#length} counts them. */
  private static final int MAX_CHARACTERS = 100_000;

  /**
   * As it may be kept: without what a text can't have, and only its start when it is over the
   * limits, the last part cut where they end.
   */
  KeptContent fitted() {
    List<KeptPart> fitted = new ArrayList<>();
    int left = MAX_CHARACTERS;
    boolean cut = false;
    for (KeptPart part : parts) {
      if (fitted.size() == MAX_POSTS || left == 0) {
        cut = true;
        break;
      }
      String text = cleaned(part.text());
      if (!FieldErrors.fits(text, left)) {
        text = FieldErrors.start(text, left);
        cut = true;
      }
      left -= FieldErrors.length(text);
      fitted.add(part.with(text.stripTrailing()));
    }
    return new KeptContent(cleaned(author), List.copyOf(fitted), incomplete || cut);
  }

  private static String cleaned(String text) {
    return PageTexts.printable(text).replaceAll("\\R", "\n").strip();
  }
}
