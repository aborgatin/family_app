package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.page.KeptContent;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import org.springframework.lang.Nullable;

/** What a Link's row says of its Kept page, so that no list reads the text (ticket #308). */
@Embeddable
record KeptSummary(
    @Column(name = "kept_posts") Integer posts,
    @Column(name = "kept_pictures") Integer pictures,
    @Column(name = "kept_incomplete") Boolean incomplete) {

  static KeptSummary of(KeptContent content) {
    return new KeptSummary(content.parts().size(), 0, content.incomplete());
  }

  /**
   * Whether it is to take the place of the Kept page there is: a complete one always, an incomplete
   * one only of an incomplete one with fewer posts.
   */
  boolean improves(@Nullable KeptSummary there) {
    return there == null || !incomplete || (there.incomplete && posts > there.posts);
  }
}
