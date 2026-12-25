package io.github.aborgatin.familyapp.links.page;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * One part of a Kept page, as it is stored and synced: plain text with its line breaks, never
 * markup, and empty for a post that says nothing; then its pictures and videos in the source's
 * order, left out of the JSON when there are none.
 */
public record KeptPart(
    Kind kind, String text, @JsonInclude(JsonInclude.Include.NON_EMPTY) List<KeptMedia> media) {

  /** What a part is; the web app shows none it doesn't know. */
  public enum Kind {
    /** A post, of a thread or alone. */
    POST
  }

  /** {@code media}: {@code null} from the JSON of a part without any. */
  public KeptPart(Kind kind, String text, @Nullable List<KeptMedia> media) {
    this.kind = kind;
    this.text = text;
    this.media = media == null ? List.of() : List.copyOf(media);
  }
}
