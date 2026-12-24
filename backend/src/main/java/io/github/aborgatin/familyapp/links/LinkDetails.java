package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;

/**
 * What a Member writes about a Link, checked: its address, http or https ({@code null} only for a
 * video from a phone), and the optional title and note, trimmed ({@code null} when blank).
 */
record LinkDetails(@Nullable String address, @Nullable String title, @Nullable String note) {

  /** http(s), a host, no white space: as the web app's {@code linkAddress.ts} checks it. */
  private static final Pattern ADDRESS =
      Pattern.compile(
          "https?://[^\\s/?#]+\\S*", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

  /**
   * The fields {@code operation} leaves on {@code link} ({@code null}: a new Link, whose address is
   * required). A Link without an address may get one, and none loses its own. Anything but a web
   * address is {@code link.address_invalid} (naming it), a text over its limit {@code
   * validation.failed}.
   */
  static LinkDetails after(Operation operation, @Nullable Link link) {
    String address =
        link == null || operation.has("address")
            ? operation.trimmedText("address")
            : link.address();
    boolean staysWithout = address == null && link != null && !operation.has("address");
    if (!staysWithout && (address == null || !ADDRESS.matcher(address).matches())) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "link.address_invalid",
          address == null ? Map.of() : Map.of("address", address));
    }
    FieldErrors errors = new FieldErrors();
    errors.optionalText("address", address, SavedLink.MAX_ADDRESS);
    String title =
        link == null || operation.has("title")
            ? errors.optionalText("title", operation.text("title"), SavedLink.MAX_TITLE)
            : link.title();
    String note =
        link == null || operation.has("note")
            ? errors.optionalText("note", operation.text("note"), SavedLink.MAX_NOTE)
            : link.note();
    errors.throwIfAny();
    return new LinkDetails(address, title, note);
  }

  /** What a Member writes about a video from their phone, which has no address. */
  static LinkDetails ofVideo(@Nullable String title, @Nullable String note) {
    FieldErrors errors = new FieldErrors();
    LinkDetails details =
        new LinkDetails(
            null,
            errors.optionalText("title", title, SavedLink.MAX_TITLE),
            errors.optionalText("note", note, SavedLink.MAX_NOTE));
    errors.throwIfAny();
    return details;
  }
}
