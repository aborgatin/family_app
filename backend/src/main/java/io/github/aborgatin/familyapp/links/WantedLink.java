package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.FieldErrors;
import java.util.Objects;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** The body of a request to get something from a Link's source: which Link. */
record WantedLink(@Nullable String linkId) {

  /** The Link's id; {@code validation.failed} without a proper one. */
  UUID id() {
    FieldErrors errors = new FieldErrors();
    UUID id = errors.requiredUuid("linkId", linkId);
    errors.throwIfAny();
    return Objects.requireNonNull(id);
  }
}
