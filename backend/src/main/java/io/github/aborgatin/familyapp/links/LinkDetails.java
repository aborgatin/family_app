package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;

/**
 * What a Member writes about a Link, checked: its address, http or https ({@code null} only for a
 * video from a phone), and the optional title, description and note, trimmed ({@code null} when
 * blank).
 */
record LinkDetails(
    @Nullable String address,
    @Nullable String title,
    @Nullable String description,
    @Nullable String note) {

  /** http(s), a host, no white space: as the web app's {@code linkAddress.ts} checks it. */
  private static final Pattern ADDRESS =
      Pattern.compile(
          "https?://[^\\s/?#]+\\S*", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

  /**
   * The fields {@code operation} leaves on {@code link} ({@code null}: a new Link, whose address is
   * required). Anything but a web address is {@code link.address_invalid} (naming it), a text over
   * its limit {@code validation.failed}, as is a description of a video from a phone. A title or
   * description equal to the page's is none of the Members' own ({@link #ownText}). The address
   * never changes, nor does a Link without one get it: a push may only repeat it ({@code
   * link.address_immutable}).
   */
  static LinkDetails after(Operation operation, @Nullable Link link) {
    String address = link == null ? newAddress(operation) : sameAddress(operation, link);
    FieldErrors errors = new FieldErrors();
    errors.optionalText("address", address, SavedLink.MAX_ADDRESS);
    String title =
        link == null || operation.has("title")
            ? ownText(
                errors.optionalText("title", operation.text("title"), SavedLink.MAX_TITLE),
                link == null ? null : link.pageTitle())
            : link.title();
    String description =
        link == null || operation.has("description")
            ? ownText(
                errors.optionalText(
                    "description", operation.text("description"), SavedLink.MAX_DESCRIPTION),
                link == null ? null : link.pageDescription())
            : link.description();
    if (address == null && description != null) {
      errors.add("description", FieldErrors.VALUE_INVALID);
    }
    String note =
        link == null || operation.has("note")
            ? errors.optionalText("note", operation.text("note"), SavedLink.MAX_NOTE)
            : link.note();
    errors.throwIfAny();
    return new LinkDetails(address, title, description, note);
  }

  /**
   * What to keep as the Members' own title or description when they write {@code text}: {@code
   * null}, none, when it is what the page says anyway, so that the page's goes on showing.
   */
  @Nullable
  private static String ownText(@Nullable String text, @Nullable String pageText) {
    return Objects.equals(text, pageText) ? null : text;
  }

  private static String newAddress(Operation operation) {
    String address = operation.trimmedText("address");
    if (address == null || !ADDRESS.matcher(address).matches()) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "link.address_invalid",
          address == null ? Map.of() : Map.of("address", address));
    }
    return address;
  }

  @Nullable
  private static String sameAddress(Operation operation, Link link) {
    return operation.fixed(
        "address",
        operation::trimmedText,
        link.address(),
        () ->
            new ApiException(
                HttpStatus.CONFLICT,
                "link.address_immutable",
                Map.of("linkId", link.id().toString())));
  }

  /** What a Member writes about a video from their phone, which has no address. */
  static LinkDetails ofVideo(@Nullable String title, @Nullable String note) {
    FieldErrors errors = new FieldErrors();
    LinkDetails details =
        new LinkDetails(
            null,
            errors.optionalText("title", title, SavedLink.MAX_TITLE),
            null,
            errors.optionalText("note", note, SavedLink.MAX_NOTE));
    errors.throwIfAny();
    return details;
  }
}
