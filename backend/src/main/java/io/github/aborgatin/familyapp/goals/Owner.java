package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.error.ApiException;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/**
 * The Member a row of this module belongs to. The one place of the module's visibility rule (spec
 * #151 "Visibility", as the Medical card's): a row is seen only by its Member, on all their
 * devices. Another Member's pull leaves it out entirely (no tombstone), and an operation on it by
 * another Member is {@code goals.not_found}.
 */
record Owner(UUID memberId) {

  /** Whether {@code viewer} sees the row. */
  boolean visibleTo(UUID viewer) {
    return memberId.equals(viewer);
  }

  /** The rejection of an operation on a row the Member can't see, or that isn't there. */
  static ApiException notFound(String param, UUID id) {
    return new ApiException(HttpStatus.NOT_FOUND, "goals.not_found", Map.of(param, id.toString()));
  }
}
