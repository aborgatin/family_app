package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.TimeOfDay;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;

/**
 * A tool call's arguments, read the way the app reads a request's fields: a missing required one or
 * a value of the wrong shape is {@code validation.failed} with the argument's name as the field
 * ({@link FieldErrors}). Each read throws at once, at the first argument that is wrong.
 */
final class ToolArguments {

  /** The {@code person} of one's own Medical card. */
  static final String ME = "me";

  private final Map<String, Object> arguments;

  /** What field names start with: empty at the top, {@code items[2].} in an array's object. */
  private final String prefix;

  ToolArguments(@Nullable Map<String, Object> arguments) {
    this(arguments, "");
  }

  /**
   * The call's arguments, with those it sent as JSON null put back by name ({@link NullArguments}):
   * the SDK leaves them out.
   */
  ToolArguments(@Nullable Map<String, Object> arguments, Set<String> nullNames) {
    this(withNulls(arguments, nullNames), "");
  }

  private static Map<String, Object> withNulls(
      @Nullable Map<String, Object> arguments, Set<String> nullNames) {
    Map<String, Object> all = new HashMap<>();
    if (arguments != null) {
      all.putAll(arguments);
    }
    nullNames.forEach(name -> all.putIfAbsent(name, null));
    return all;
  }

  private ToolArguments(@Nullable Map<String, Object> arguments, String prefix) {
    this.arguments = arguments == null ? Map.of() : arguments;
    this.prefix = prefix;
  }

  /** Whether the call carries the argument, even as {@code null}. */
  boolean has(String name) {
    return arguments.containsKey(name);
  }

  /** The argument as the call sent it (JSON types: text, number, boolean, {@code null}…). */
  @Nullable
  Object raw(String name) {
    return arguments.get(name);
  }

  /** A UUID, or {@code null} when it is left out or {@code null}. */
  @Nullable
  UUID uuid(String name) {
    FieldErrors errors = new FieldErrors();
    UUID value = errors.uuid(field(name), text(name));
    errors.throwIfAny();
    return value;
  }

  /** Optional text, trimmed: {@code null} when left out or blank. */
  @Nullable
  String optionalText(String name) {
    return FieldErrors.trimmed(text(name));
  }

  /** {@link #optionalText(String)}, {@code too_long} over {@code max} code points. */
  @Nullable
  String optionalText(String name, int max) {
    FieldErrors errors = new FieldErrors();
    String value = errors.optionalText(field(name), text(name), max);
    errors.throwIfAny();
    return value;
  }

  /** The enum constant by its name, case ignored; {@code required} when left out. */
  <E extends Enum<E>> E requiredChoice(String name, E[] values) {
    return choice(name, values).orElseThrow(() -> failed(field(name), FieldErrors.REQUIRED));
  }

  /**
   * An array of 1 to {@code max} objects, each read as its own arguments with field names such as
   * {@code items[2].name}; {@code required} when left out or empty, {@code value.invalid} when
   * longer or not an array of objects.
   */
  List<ToolArguments> objects(String name, int max) {
    if (isNone(name)) {
      throw failed(field(name), FieldErrors.REQUIRED);
    }
    List<?> list = list(name, max);
    List<ToolArguments> objects = new ArrayList<>();
    for (int i = 0; i < list.size(); i++) {
      if (!(list.get(i) instanceof Map<?, ?> object)) {
        throw failed(field(name) + "[" + i + "]", FieldErrors.VALUE_INVALID);
      }
      Map<String, Object> fields = new LinkedHashMap<>();
      object.forEach((key, field) -> fields.put(String.valueOf(key), field));
      objects.add(new ToolArguments(fields, field(name) + "[" + i + "]."));
    }
    return objects;
  }

  /** {@link #objects}, but {@code null} or an empty array is none. */
  List<ToolArguments> optionalObjects(String name, int max) {
    return isNone(name) ? List.of() : objects(name, max);
  }

  /**
   * An array of at most {@code max} texts, each trimmed; {@code null} or empty is none. A blank one
   * is {@code required} under its own name ({@code steps[2]}).
   */
  List<String> texts(String name, int max) {
    if (isNone(name)) {
      return List.of();
    }
    List<?> list = list(name, max);
    List<String> texts = new ArrayList<>();
    for (int i = 0; i < list.size(); i++) {
      String entry = name + "[" + i + "]";
      if (!(list.get(i) instanceof String text)) {
        throw failed(field(entry), FieldErrors.VALUE_INVALID);
      }
      String trimmed = FieldErrors.trimmed(text);
      if (trimmed == null) {
        throw failed(field(entry), FieldErrors.REQUIRED);
      }
      texts.add(trimmed);
    }
    return texts;
  }

  /** {@link #texts}, one or more ({@code required} for an empty array); empty when left out. */
  Optional<List<String>> someTexts(String name, int max) {
    if (arguments.get(name) == null) {
      return Optional.empty();
    }
    if (isNone(name)) {
      throw failed(field(name), FieldErrors.REQUIRED);
    }
    return Optional.of(texts(name, max));
  }

  /** The array; {@code value.invalid} when it is longer than {@code max}, or no array. */
  private List<?> list(String name, int max) {
    if (!(arguments.get(name) instanceof List<?> list) || list.size() > max) {
      throw failed(field(name), FieldErrors.VALUE_INVALID);
    }
    return list;
  }

  private boolean isNone(String name) {
    Object value = arguments.get(name);
    return value == null || (value instanceof List<?> list && list.isEmpty());
  }

  private String field(String name) {
    return prefix + name;
  }

  UUID requiredUuid(String name) {
    FieldErrors errors = new FieldErrors();
    UUID value = errors.requiredUuid(field(name), text(name));
    errors.throwIfAny();
    return value;
  }

  /** The text, trimmed; {@code required} when missing or blank. */
  String requiredText(String name) {
    String value = FieldErrors.trimmed(text(name));
    if (value == null) {
      throw failed(field(name), FieldErrors.REQUIRED);
    }
    return value;
  }

  /** {@link #requiredText(String)}, {@code too_long} over {@code max} code points. */
  String requiredText(String name, int max) {
    FieldErrors errors = new FieldErrors();
    String value = errors.requiredText(field(name), text(name), max);
    errors.throwIfAny();
    return value;
  }

  /**
   * The text as sent, untrimmed and possibly empty; {@code required} when left out, {@code
   * value_invalid} when it is not text ({@code null} included).
   */
  String requiredString(String name) {
    if (!(raw(name) instanceof String value)) {
      throw failed(field(name), has(name) ? FieldErrors.VALUE_INVALID : FieldErrors.REQUIRED);
    }
    return value;
  }

  /** The enum constant by its name, case ignored; empty when the argument is left out. */
  <E extends Enum<E>> Optional<E> choice(String name, E[] values) {
    String text = text(name);
    FieldErrors errors = new FieldErrors();
    E value =
        errors.choice(field(name), text == null ? null : text.toUpperCase(Locale.ROOT), values);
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
    throw failed(field(name), FieldErrors.VALUE_INVALID);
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
        && FieldErrors.isWhole(number.doubleValue())
        && number.doubleValue() >= min
        && number.doubleValue() <= max) {
      return Optional.of(number.intValue());
    }
    throw failed(field(name), FieldErrors.VALUE_INVALID);
  }

  /** A whole number from {@code min} to {@code max}; {@code required} when left out. */
  int requiredNumber(String name, int min, int max) {
    return number(name, min, max).orElseThrow(() -> failed(field(name), FieldErrors.REQUIRED));
  }

  /**
   * Whose Medical card (spec #167 "Tools"): {@code "me"}, the Member's own, as {@code null}; else a
   * Child's id. {@code required} when left out, {@code value.invalid} when neither.
   */
  @Nullable
  UUID person(String name) {
    String value = requiredText(name);
    if (ME.equalsIgnoreCase(value)) {
      return null;
    }
    return requiredUuid(name);
  }

  /**
   * Distinct whole numbers from 1 up, in the order sent; {@code null} when the argument is left
   * out, {@code value.invalid} when anything else.
   */
  @Nullable
  List<Integer> pages(String name) {
    Object value = arguments.get(name);
    if (value == null) {
      return null;
    }
    if (!(value instanceof List<?> list) || list.isEmpty()) {
      throw failed(field(name), FieldErrors.VALUE_INVALID);
    }
    List<Integer> pages = new ArrayList<>();
    for (Object page : list) {
      if (!(page instanceof Number number)
          || !FieldErrors.isWhole(number.doubleValue())
          || number.doubleValue() < 1
          || number.doubleValue() > Integer.MAX_VALUE
          || pages.contains(number.intValue())) {
        throw failed(field(name), FieldErrors.VALUE_INVALID);
      }
      pages.add(number.intValue());
    }
    return pages;
  }

  /** A number (a temperature); empty when the argument is left out or {@code null}. */
  Optional<Double> decimal(String name) {
    Object value = arguments.get(name);
    if (value == null) {
      return Optional.empty();
    }
    if (value instanceof Number number) {
      return Optional.of(number.doubleValue());
    }
    throw failed(field(name), FieldErrors.VALUE_INVALID);
  }

  /** A number; {@code required} when left out. */
  double requiredDecimal(String name) {
    return decimal(name).orElseThrow(() -> failed(field(name), FieldErrors.REQUIRED));
  }

  /** A day as {@code YYYY-MM-DD}; {@code required} when left out. */
  LocalDate requiredDate(String name) {
    String text = requiredText(name);
    try {
      return LocalDate.parse(text);
    } catch (DateTimeParseException e) {
      throw failed(field(name), FieldErrors.VALUE_INVALID);
    }
  }

  /** A time of day as {@code HH:mm}; {@code null} when left out. */
  @Nullable
  LocalTime time(String name) {
    String text = optionalText(name);
    if (text == null) {
      return null;
    }
    try {
      return TimeOfDay.parse(text);
    } catch (DateTimeParseException e) {
      throw failed(field(name), FieldErrors.VALUE_INVALID);
    }
  }

  /** A day with an optional time, as written: {@code time} {@code null} without one. */
  record DayAndTime(LocalDate date, @Nullable LocalTime time) {}

  /**
   * When an Illness event was, as written: {@code YYYY-MM-DD}, or with a time {@code
   * YYYY-MM-DDTHH:mm} (a space for the {@code T} too); {@code required} when left out.
   */
  DayAndTime requiredDayAndTime(String name) {
    String text = requiredText(name);
    String[] parts = text.split("[T ]", -1);
    try {
      if (parts.length == 1) {
        return new DayAndTime(LocalDate.parse(parts[0]), null);
      }
      if (parts.length == 2) {
        return new DayAndTime(LocalDate.parse(parts[0]), TimeOfDay.parse(parts[1]));
      }
    } catch (DateTimeParseException e) {
      // value.invalid below
    }
    throw failed(field(name), FieldErrors.VALUE_INVALID);
  }

  /**
   * An Assistant import's id: text the Assistant chose, trimmed, at most {@link #MAX_IMPORT_ID}
   * characters ({@code value.invalid} when longer); {@code null} when left out.
   */
  @Nullable
  String importId(String name) {
    String value = optionalText(name);
    if (value != null && value.length() > MAX_IMPORT_ID) {
      throw failed(field(name), FieldErrors.VALUE_INVALID);
    }
    return value;
  }

  /** The longest {@code importId}. */
  static final int MAX_IMPORT_ID = 64;

  /** A month as {@code YYYY-MM}; empty when the argument is left out. */
  Optional<YearMonth> month(String name) {
    String text = text(name);
    if (text == null) {
      return Optional.empty();
    }
    try {
      return Optional.of(YearMonth.parse(text.trim()));
    } catch (DateTimeParseException e) {
      throw failed(field(name), FieldErrors.VALUE_INVALID);
    }
  }

  /** A day as {@code YYYY-MM-DD}; empty when the argument is left out. */
  Optional<LocalDate> day(String name) {
    String text = text(name);
    if (text == null) {
      return Optional.empty();
    }
    try {
      return Optional.of(LocalDate.parse(text.trim()));
    } catch (DateTimeParseException e) {
      throw failed(field(name), FieldErrors.VALUE_INVALID);
    }
  }

  /** A month as {@code YYYY-MM}; {@code required} when left out. */
  YearMonth requiredMonth(String name) {
    return month(name).orElseThrow(() -> failed(field(name), FieldErrors.REQUIRED));
  }

  /** A number; {@code required} when left out, {@code value_invalid} when not a number. */
  Number requiredNumber(String name) {
    Object value = arguments.get(name);
    if (value instanceof Number number) {
      return number;
    }
    throw failed(field(name), value == null ? FieldErrors.REQUIRED : FieldErrors.VALUE_INVALID);
  }

  @Nullable
  private String text(String name) {
    Object value = arguments.get(name);
    if (value == null || value instanceof String) {
      return (String) value;
    }
    throw failed(field(name), FieldErrors.VALUE_INVALID);
  }

  /** {@code validation.failed} with this one field error. */
  private static ApiException failed(String name, String code) {
    return failed(name, code, Map.of());
  }

  /**
   * {@code validation.failed} with this one field error and more params, for a value the tool
   * itself finds invalid (a page past a PDF's last, with {@code pageCount}).
   */
  static ApiException failed(String name, String code, Map<String, Object> more) {
    Map<String, Object> params = new LinkedHashMap<>(more);
    params.put("errors", List.of(Map.of("field", name, "code", code)));
    return new ApiException(HttpStatus.BAD_REQUEST, ToolErrors.VALIDATION_FAILED, params);
  }
}
