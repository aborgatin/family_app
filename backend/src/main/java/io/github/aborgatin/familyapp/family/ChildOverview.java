package io.github.aborgatin.familyapp.family;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Child as the whole Family sees them ({@link Children#overview}): name, birthday and age in full
 * years ({@code null} without a birthday), Child color and Child avatar codes ({@code null} for no
 * avatar), and their Child profile: the latest value of each Child field, in the fields' order,
 * fields without a value (or with a cleared one) left out.
 */
public record ChildOverview(
    UUID id,
    String name,
    @Nullable LocalDate birthday,
    @Nullable Integer age,
    String color,
    @Nullable String avatar,
    List<ProfileValue> profile) {

  /** One Child field's latest value; a DATE value is {@code YYYY-MM-DD}. */
  public record ProfileValue(UUID fieldId, String field, String value) {}
}
