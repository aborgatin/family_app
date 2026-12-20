package io.github.aborgatin.familyapp.medical;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * Adding a Document to a Medical card from another module (an Assistant's upload, spec #167 "Upload
 * in two steps"; ticket #180): the app's own upload, with the same checks and the same storage
 * (encrypted, in the file store), for a file whose bytes arrived some other way than the web app's
 * form. The Document is on no Illness event; a sync upsert attaches it to one.
 */
public interface DocumentUploads {

  /** The content types of PDF, JPEG and PNG files: what an Assistant may upload. */
  Set<String> PDF_JPEG_PNG = Set.of("application/pdf", "image/jpeg", "image/png");

  /**
   * Adds the file as the Document {@code id} on the uploader's own card ({@code childId} {@code
   * null}) or a Child's, titled and dated so. The type is told by the file's content; one not in
   * {@code accepted} (content types) is {@code document.unsupported_type} (415), a file over the
   * app's limit {@code document.too_large} (413), a card the uploader doesn't see {@code
   * medical.not_found}. Answers the Document's id and Version.
   */
  Uploaded upload(
      UUID uploader,
      @Nullable UUID childId,
      UUID id,
      String title,
      LocalDate date,
      byte[] file,
      Set<String> accepted);

  /** The largest file a Document may have, in bytes (20 MB). */
  long maxSize();

  /** A Document just added: its id and Version. */
  record Uploaded(UUID id, long version) {}
}
