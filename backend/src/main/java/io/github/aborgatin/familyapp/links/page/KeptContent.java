package io.github.aborgatin.familyapp.links.page;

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

  public static final int MAX_POSTS = 100;

  /** Of all the parts together, counted as people do: an emoji is one. */
  public static final int MAX_CHARACTERS = 100_000;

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
      int length = text.codePointCount(0, text.length());
      if (length > left) {
        text = text.substring(0, text.offsetByCodePoints(0, left)).stripTrailing();
        length = left;
        cut = true;
      }
      left -= length;
      fitted.add(part.with(text));
    }
    return new KeptContent(cleaned(author), List.copyOf(fitted), incomplete || cut);
  }

  private static String cleaned(String text) {
    return PageTexts.printable(text).replaceAll("\\R", "\n").strip();
  }
}
