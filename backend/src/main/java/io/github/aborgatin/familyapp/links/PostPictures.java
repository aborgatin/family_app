package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.files.EncryptedFiles;
import io.github.aborgatin.familyapp.links.page.KeptContent;
import io.github.aborgatin.familyapp.links.page.KeptMedia;
import io.github.aborgatin.familyapp.links.page.KeptPart;
import io.github.aborgatin.familyapp.links.page.PageMedia;
import io.github.aborgatin.familyapp.links.page.PagePart;
import io.github.aborgatin.familyapp.links.preview.PictureFetch;
import io.github.aborgatin.familyapp.picture.SmallPictures.Picture;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Component;

/**
 * The pictures of Kept pages (spec #305, ticket #310), JPEGs kept encrypted under {@code
 * post-pictures/}. An object never changes: the Kept page names its pictures' ids, and one that
 * none names is deleted ({@link UnusedPostPictures}).
 */
@Component
class PostPictures {

  /** Far longer than getting all the pictures of one page takes. */
  private static final Duration GETTING = Duration.ofHours(3);

  private final PictureFetch fetch;
  private final EncryptedFiles files;
  private final UnusedPostPictures unused;
  private final KeptPageRepository pages;
  private final LinkRepository links;
  private final SeenPictures seen;
  private final Clock clock;

  PostPictures(
      PictureFetch fetch,
      EncryptedFiles files,
      UnusedPostPictures unused,
      KeptPageRepository pages,
      LinkRepository links,
      SeenPictures seen,
      Clock clock) {
    this.fetch = fetch;
    this.files = files;
    this.unused = unused;
    this.pages = pages;
    this.links = links;
    this.seen = seen;
    this.clock = clock;
  }

  /**
   * Gets and stores the pictures of what was read, one after another: up to minutes, with no
   * transaction open. One that can't be got makes the page incomplete. Until {@link
   * UnusedPostPictures#used} they are unused, and go by themselves after a crash; whoever doesn't
   * use them calls {@link #discard}. When the store fails, nothing is left and the exception goes
   * on. {@code stopped}: get no more.
   */
  KeptDraft store(KeptContent content, BooleanSupplier stopped) {
    List<UUID> stored = new ArrayList<>();
    boolean whole = false;
    try {
      List<KeptPart> parts = new ArrayList<>();
      boolean missing = false;
      for (PagePart part : content.parts()) {
        List<KeptMedia> media = new ArrayList<>();
        for (PageMedia one : part.media()) {
          Optional<KeptMedia> kept =
              one.picture()
                  .filter(address -> !stopped.getAsBoolean())
                  .flatMap(fetch::get)
                  .map(picture -> stored(one.kind(), picture, stored));
          missing |= kept.isEmpty();
          kept.or(() -> placeOf(one.kind())).ifPresent(media::add);
        }
        parts.add(new KeptPart(part.kind(), part.text(), media));
      }
      whole = true;
      return new KeptDraft(
          content.author(), parts, content.incomplete() || missing, content.videos());
    } finally {
      if (!whole) {
        stored.forEach(unused::add);
      }
    }
  }

  private KeptMedia stored(KeptMedia.Kind kind, Picture picture, List<UUID> stored) {
    UUID pictureId = UUID.randomUUID();
    unused.uploading(pictureId, clock.instant().plus(GETTING));
    stored.add(pictureId);
    files.put(UnusedPostPictures.objectKey(pictureId), picture.jpeg());
    return new KeptMedia(kind, pictureId, picture.width(), picture.height(), false);
  }

  /** What stays without its picture: a video, which still plays at its source. */
  private static Optional<KeptMedia> placeOf(KeptMedia.Kind kind) {
    return kind == KeptMedia.Kind.VIDEO
        ? Optional.of(new KeptMedia(kind, null, null, null, false))
        : Optional.empty();
  }

  /** The pictures of a draft that became no Kept page are deleted. */
  void discard(KeptDraft draft) {
    draft.pictureIds().forEach(unused::add);
  }

  /** The picture, a JPEG, as {@link SeenPictures#read}. */
  byte[] read(UUID pictureId, UUID memberId) {
    return seen.read(
        pages.findByPicture(pictureId).flatMap(page -> links.findById(page.linkId())),
        pictureId,
        UnusedPostPictures.objectKey(pictureId),
        memberId);
  }
}
