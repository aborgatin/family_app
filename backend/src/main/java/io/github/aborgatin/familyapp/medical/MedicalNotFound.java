package io.github.aborgatin.familyapp.medical;

import io.github.aborgatin.familyapp.error.ApiException;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/**
 * The rejection of an operation on a Medical card's row the Member can't see, or that isn't there:
 * {@code medical.not_found}, the same for both ({@code family.Person} says who sees a card).
 */
final class MedicalNotFound {

  private MedicalNotFound() {}

  static ApiException of(String param, UUID id) {
    return new ApiException(
        HttpStatus.NOT_FOUND, "medical.not_found", Map.of(param, id.toString()));
  }
}
