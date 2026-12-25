package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.page.KeptMedia;
import io.github.aborgatin.familyapp.links.page.KeptPart;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** What becomes a Link's Kept page, its pictures stored already ({@link PostPictures#store}). */
record KeptDraft(String author, List<KeptPart> parts, boolean incomplete) {

  /** Every stored picture, the covers of videos too. */
  List<UUID> pictureIds() {
    return parts.stream()
        .flatMap(part -> part.media().stream())
        .map(KeptMedia::pictureId)
        .filter(Objects::nonNull)
        .toList();
  }
}
