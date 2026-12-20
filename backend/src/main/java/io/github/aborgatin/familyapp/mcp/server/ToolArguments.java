package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;

/**
 * A tool call's arguments, read the way the app reads a request's fields: a missing required one or
 * a value of the wrong shape is {@code validation.failed} with the argument's name as the field
 * ({@link FieldErrors}). Each read throws at once, at the first argument that is wrong.
 */
final class ToolArguments {

  private final Map<String, Object> arguments;

  ToolArguments(@Nullable Map<String, Object> arguments) {
    this.arguments = arguments == null ? Map.of() : arguments;
  }

  UUID requiredUuid(String name) {
    FieldErrors errors = new FieldErrors();
    UUID value = errors.requiredUuid(name, text(name));
    errors.throwIfAny();
    return value;
  }

  /** The text, trimmed; {@code required} when missing or blank. */
  String requiredText(String name) {
    String value = FieldErrors.trimmed(text(name));
    if (value == null) {
      throw failed(name, FieldErrors.REQUIRED);
    }
    return value;
  }

  /** The enum constant by its name, case ignored; empty when the argument is left out. */
  <E extends Enum<E>> Optional<E> choice(String name, E[] values) {
    String text = text(name);
    FieldErrors errors = new FieldErrors();
    E value = errors.choice(name, text == null ? null : text.toUpperCase(Locale.ROOT), values);
    errors.throwIfAny();
    return Optional.ofNullable(value);
  }

  boolean flag(String name, boolean otherwise) {
    Object value = arguments.get(name);
    if (value == null) {
      return otherwise;
    }
    if (value instanceof Boolean flag) {
      return flag;
    }
    throw failed(name, FieldErrors.VALUE_INVALID);
  }

  /** A whole number from {@code min} to {@code max}, or {@code otherwise} when left out. */
  int number(String name, int otherwise, int min, int max) {
    return number(name, min, max).orElse(otherwise);
  }

  /** A whole number from {@code min} to {@code max}; empty when the argument is left out. */
  Optional<Integer> number(String name, int min, int max) {
    Object value = arguments.get(name);
    if (value == null) {
      return Optional.empty();
    }
    if (value instanceof Number number
        && number.doubleValue() == Math.rint(number.doubleValue())
        && number.doubleValue() >= min
        && number.doubleValue() <= max) {
      return Optional.of(number.intValue());
    }
    throw failed(name, FieldErrors.VALUE_INVALID);
  }

  /** A month as {@code YYYY-MM}; empty when the argument is left out. */
  Optional<YearMonth> month(String name) {
    String text = text(name);
    if (text == null) {
      return Optional.empty();
    }
    try {
      return Optional.of(YearMonth.parse(text.trim()));
    } catch (DateTimeParseException e) {
      throw failed(name, FieldErrors.VALUE_INVALID);
    }
  }

  @Nullable
  private String text(String name) {
    Object value = arguments.get(name);
    if (value == null || value instanceof String) {
      return (String) value;
    }
    throw failed(name, FieldErrors.VALUE_INVALID);
  }

  /** {@code validation.failed} with this one field error. */
  private static ApiException failed(String name, String code) {
    return new ApiException(
        HttpStatus.BAD_REQUEST,
        "validation.failed",
        Map.of("errors", List.of(Map.of("field", name, "code", code))));
  }
}
