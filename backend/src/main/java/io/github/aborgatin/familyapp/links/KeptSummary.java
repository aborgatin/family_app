package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.page.KeptMedia;
import io.github.aborgatin.familyapp.links.page.KeptPart;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import org.springframework.lang.Nullable;

/**
 * What a Link's row says of its Kept page, so that no list reads the text (ticket #308).
 *
 * @param posts none of an article, which alone is so ({@code isArticle} in the web app, ticket
 *     #319)
 */
@Embeddable
record KeptSummary(
    @Column(name = "kept_posts") Integer posts,
    @Column(name = "kept_pictures") Integer pictures,
    @Column(name = "kept_incomplete") Boolean incomplete) {

  /** Videos are not counted among the pictures, though each has a cover. */
  static KeptSummary of(KeptDraft draft) {
    long pictures =
        draft.parts().stream()
            .flatMap(part -> part.media().stream())
            .filter(media -> media.kind() == KeptMedia.Kind.PICTURE)
            .count();
    long posts = draft.parts().stream().filter(part -> part.kind() == KeptPart.Kind.POST).count();
    return new KeptSummary((int) posts, (int) pictures, draft.incomplete());
  }

  /**
   * Whether it is to take the place of the Kept page there is: a complete one always, an incomplete
   * one never of a complete one. Of another incomplete one, when it has more (posts, or as many
   * posts and more pictures); {@code asked}, a Member asked for it: unless it has less, as its text
   * may be another.
   */
  boolean replaces(@Nullable KeptSummary there, boolean asked) {
    if (there == null || !incomplete) {
      return true;
    }
    return there.incomplete && (asked ? !there.hasMoreThan(this) : hasMoreThan(there));
  }

  private boolean hasMoreThan(KeptSummary there) {
    int morePosts = posts.compareTo(there.posts);
    return morePosts > 0 || (morePosts == 0 && pictures > there.pictures);
  }
}
