package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.page.KeptMedia;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** What a Link's row says of its Kept page, so that no list reads the text (ticket #308). */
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
    return new KeptSummary(draft.parts().size(), (int) pictures, draft.incomplete());
  }
}
