package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.page.KeptContent;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** What a Link's row says of its Kept page, so that no list reads the text (ticket #308). */
@Embeddable
record KeptSummary(
    @Column(name = "kept_posts") Integer posts,
    @Column(name = "kept_pictures") Integer pictures,
    @Column(name = "kept_incomplete") Boolean incomplete) {

  static KeptSummary of(KeptContent content) {
    return new KeptSummary(content.parts().size(), 0, content.incomplete());
  }
}
