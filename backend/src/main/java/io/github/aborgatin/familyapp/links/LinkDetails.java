package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;

/**
 * What a Member writes about a Link, checked: its address, http or https, and the optional title
 * and note, trimmed ({@code null} when blank).
 */
record LinkDetails(String address, @Nullable String title, @Nullable String note) {

  private static final int MAX_ADDRESS = 4000;
  private static final int MAX_TITLE = 300;
  private static final int MAX_NOTE = 4000;

  /** http(s), a host, no white space: as the web app's {@code linkAddress.ts} checks it. */
  private static final Pattern ADDRESS =
      Pattern.compile(
          "https?://[^\\s/?#]+\\S*", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

  /**
   * The fields {@code operation} leaves on {@code link} ({@code null}: a new Link, whose address is
   * required). Anything but a web address is {@code link.address_invalid} (naming it), a text over
   * its limit {@code validation.failed}.
   */
  static LinkDetails after(Operation operation, @Nullable Link link) {
    String address =
        link == null || operation.has("address")
            ? operation.trimmedText("address")
            : link.address();
    if (address == null || !ADDRESS.matcher(address).matches()) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "link.address_invalid",
          address == null ? Map.of() : Map.of("address", address));
    }
    FieldErrors errors = new FieldErrors();
    errors.requiredText("address", address, MAX_ADDRESS);
    String title =
        link == null || operation.has("title")
            ? errors.optionalText("title", operation.text("title"), MAX_TITLE)
            : link.title();
    String note =
        link == null || operation.has("note")
            ? errors.optionalText("note", operation.text("note"), MAX_NOTE)
            : link.note();
    errors.throwIfAny();
    return new LinkDetails(address, title, note);
  }
}
