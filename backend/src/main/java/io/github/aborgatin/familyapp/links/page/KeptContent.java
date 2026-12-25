package io.github.aborgatin.familyapp.links.page;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.links.preview.PageTexts;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What a page says and shows, in the one form of every source (spec #305): who wrote it and its
 * parts in order.
 *
 * @param incomplete the page has more than this: over the limits, or beyond what could be read
 */
public record KeptContent(String author, List<PagePart> parts, boolean incomplete) {

  /** An article's paragraphs aren't counted: they have the limit of characters alone. */
  static final int MAX_POSTS = 100;

  /** Of all the parts together, the covers of videos too: each is a file to keep. */
  private static final int MAX_PICTURES = 100;

  /** Of all the parts together, as {@link FieldErrors#length} counts them. */
  private static final int MAX_CHARACTERS = 100_000;

  /**
   * As it may be kept: without what a text can't have, and only its start when it is over the
   * limits, the last part cut where they end. Pictures over theirs are left out, not the texts
   * after them.
   */
  KeptContent fitted() {
    List<PagePart> fitted = new ArrayList<>();
    int left = MAX_CHARACTERS;
    int picturesLeft = MAX_PICTURES;
    int posts = 0;
    boolean cut = false;
    for (PagePart part : parts) {
      posts += part.kind() == KeptPart.Kind.POST ? 1 : 0;
      if (posts > MAX_POSTS || left == 0) {
        cut = true;
        break;
      }
      String text = cleaned(part.text());
      if (!FieldErrors.fits(text, left)) {
        text = FieldErrors.start(text, left);
        cut = true;
      }
      left -= FieldErrors.length(text);
      List<PageMedia> media = part.media();
      if (media.size() > picturesLeft) {
        media = media.subList(0, picturesLeft);
        cut = true;
      }
      picturesLeft -= media.size();
      fitted.add(new PagePart(part.kind(), text.stripTrailing(), List.copyOf(media)));
    }
    return new KeptContent(cleaned(author), List.copyOf(fitted), incomplete || cut);
  }

  /** The file of every video the parts show, in order; empty for one the page doesn't give. */
  public List<Optional<PageVideo>> videos() {
    return parts.stream()
        .flatMap(part -> part.media().stream())
        .filter(one -> one.kind() == KeptMedia.Kind.VIDEO)
        .map(PageMedia::video)
        .toList();
  }

  private static String cleaned(String text) {
    return PageTexts.printable(text).replaceAll("\\R", "\n").strip();
  }
}
