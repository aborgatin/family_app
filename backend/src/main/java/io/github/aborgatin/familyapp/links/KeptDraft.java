package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.page.KeptMedia;
import io.github.aborgatin.familyapp.links.page.KeptPart;
import io.github.aborgatin.familyapp.links.page.PageVideo;
import io.github.aborgatin.familyapp.links.preview.PictureFetch;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * What becomes a Link's Kept page, its pictures stored already ({@link PostPictures#store}).
 *
 * @param videos the files of the videos the parts show, each in its place among them
 * @param withheld it lacks a picture that could be had from elsewhere ({@link PictureFetch.Got})
 */
record KeptDraft(
    String author,
    List<KeptPart> parts,
    boolean incomplete,
    List<Optional<PageVideo>> videos,
    boolean withheld) {

  /** Every stored picture, the covers of videos too. */
  List<UUID> pictureIds() {
    return parts.stream()
        .flatMap(part -> part.media().stream())
        .map(KeptMedia::pictureId)
        .filter(Objects::nonNull)
        .toList();
  }

  /** The same, the video at this place among {@link #videos} being the Link's; none below 0. */
  KeptDraft withLinkVideo(int place) {
    List<KeptPart> marked = new ArrayList<>();
    int next = 0;
    for (KeptPart part : parts) {
      List<KeptMedia> media = new ArrayList<>();
      for (KeptMedia one : part.media()) {
        boolean video = one.kind() == KeptMedia.Kind.VIDEO;
        media.add(video && next == place ? one.asLinkVideo() : one);
        next += video ? 1 : 0;
      }
      marked.add(new KeptPart(part.kind(), part.text(), media));
    }
    return new KeptDraft(author, marked, incomplete, videos, withheld);
  }
}
