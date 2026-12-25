package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.files.EncryptedFiles;
import io.github.aborgatin.familyapp.links.page.KeptContent;
import io.github.aborgatin.familyapp.links.page.KeptMedia;
import io.github.aborgatin.familyapp.links.page.KeptPart;
import io.github.aborgatin.familyapp.links.page.PageMedia;
import io.github.aborgatin.familyapp.links.page.PagePart;
import io.github.aborgatin.familyapp.links.preview.PictureFetch;
import io.github.aborgatin.familyapp.picture.SmallPictures.Picture;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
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
   * transaction open. When the store fails, nothing is left and the exception goes on. Whoever
   * doesn't use the draft calls {@link #discard}. {@code stopped}: get no more.
   */
  KeptDraft store(KeptContent content, BooleanSupplier stopped) {
    Gathering gathering = gather(content);
    boolean whole = false;
    try {
      for (Optional<URI> next = gathering.next(); next.isPresent(); next = gathering.next()) {
        gathering.got(stopped.getAsBoolean() ? new PictureFetch.Got.None() : fetch.get(next.get()));
      }
      whole = true;
      return gathering.draft();
    } finally {
      if (!whole) {
        gathering.discard();
      }
    }
  }

  /** The pictures of what was read, still to be got one by one, wherever from. */
  Gathering gather(KeptContent content) {
    return new Gathering(content);
  }

  /**
   * One page's pictures on the way in: each {@link #next} is {@link #got}, and stored. One that
   * can't be had makes the page incomplete. Until {@link UnusedPostPictures#used} they are unused,
   * and go by themselves when this is left behind, or at once by {@link #discard}.
   */
  final class Gathering {

    private final KeptContent content;
    private final List<PageMedia> wanted;

    /** What became of the {@link #wanted} so far, in their order. */
    private final List<Optional<KeptMedia>> media = new ArrayList<>();

    private final List<UUID> stored = new ArrayList<>();

    private boolean withheld;

    private boolean unanswered;

    private Gathering(KeptContent content) {
      this.content = content;
      this.wanted = content.parts().stream().flatMap(part -> part.media().stream()).toList();
    }

    /** Where the next picture is; empty when all were got. */
    Optional<URI> next() {
      while (media.size() < wanted.size()) {
        Optional<URI> address = wanted.get(media.size()).picture();
        if (address.isPresent()) {
          return address;
        }
        media.add(Optional.empty());
      }
      return Optional.empty();
    }

    /** The {@link #next} one, or that it can't be had. */
    void got(PictureFetch.Got got) {
      KeptMedia.Kind kind = wanted.get(media.size()).kind();
      media.add(
          got instanceof PictureFetch.Got.Found found
              ? Optional.of(stored(kind, found.picture(), stored))
              : Optional.empty());
      withheld |= got.withheld();
      unanswered |= got instanceof PictureFetch.Got.NotNow;
    }

    /** Whether one is missing only because there was no answer: another time it may be there. */
    boolean unanswered() {
      return unanswered;
    }

    /** The page with all of them, once there is no {@link #next}. */
    KeptDraft draft() {
      Iterator<Optional<KeptMedia>> each = media.iterator();
      List<KeptPart> parts = new ArrayList<>();
      for (PagePart part : content.parts()) {
        List<KeptMedia> shown = new ArrayList<>();
        for (PageMedia one : part.media()) {
          each.next().or(() -> placeOf(one.kind())).ifPresent(shown::add);
        }
        parts.add(new KeptPart(part.kind(), part.text(), shown));
      }
      boolean missing = media.stream().anyMatch(Optional::isEmpty);
      return new KeptDraft(
          content.author(), parts, content.incomplete() || missing, content.videos(), withheld);
    }

    void discard() {
      stored.forEach(unused::add);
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
