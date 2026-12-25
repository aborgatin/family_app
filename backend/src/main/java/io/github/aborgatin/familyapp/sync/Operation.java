package io.github.aborgatin.familyapp.sync;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.lang.Nullable;

/**
 * One Outbox operation as a {@link SyncableTable} receives it: the record {@code id}, whether it is
 * an {@code upsert} or a {@code delete}, the fields it carries (an upsert only the changed ones; a
 * delete none, but for what a table asks to know about it: a schedule version's {@code changedOn}),
 * and the Member who pushed it.
 *
 * <p>An upsert of an unknown id creates the record and must carry every required field; of a known
 * id it changes only the fields it carries (Last write wins per field, by server arrival).
 *
 * <p>{@code via} is the Assistant the Member wrote through ({@code Claude}, {@code ChatGPT}; spec
 * #167 "Notifications through an Assistant"), {@code null} for the Member's own device. {@code
 * quiet} writes send no Notifications (an Assistant import; ticket #179): a table that publishes a
 * Notification's event leaves it out then. A device's push is never quiet.
 */
public record Operation(
    UUID memberId,
    UUID id,
    Type type,
    Map<String, Object> fields,
    @Nullable String via,
    boolean quiet) {

  /** An operation that may send Notifications. */
  public Operation(
      UUID memberId, UUID id, Type type, Map<String, Object> fields, @Nullable String via) {
    this(memberId, id, type, fields, via, false);
  }

  /** What an operation does to its record. */
  public enum Type {
    UPSERT,
    DELETE
  }

  /** Whether the upsert carries this field (even as {@code null}). */
  public boolean has(String field) {
    return fields.containsKey(field);
  }

  /**
   * A field the upsert may leave out but never send as {@code null}: {@code null} when it is
   * absent, else {@code read}'s value ({@link #uuid}, {@link #bool}…), where {@code null} is {@code
   * 400 validation.failed} with {@code value.invalid} for the field.
   */
  @Nullable
  public <T> T optionalNonNull(String field, Function<String, T> read) {
    if (!has(field)) {
      return null;
    }
    T value = read.apply(field);
    if (value == null) {
      new FieldErrors().add(field, FieldErrors.VALUE_INVALID).throwIfAny();
    }
    return value;
  }

  /**
   * The {@code stored} value of a known record's field that never changes once created: the upsert
   * may only repeat it, as {@code read} gives it ({@link #uuid}, {@link #trimmedText}…). Another
   * value, or {@code null} for one that is there, is {@code refusal}.
   */
  @Nullable
  public <T> T fixed(
      String field, Function<String, T> read, @Nullable T stored, Supplier<ApiException> refusal) {
    if (has(field) && !Objects.equals(read.apply(field), stored)) {
      throw refusal.get();
    }
    return stored;
  }

  /**
   * The field as text, or {@code null} when it is absent or {@code null}. A value of another JSON
   * type is {@code 400 validation.failed} with {@code value.invalid} for the field.
   */
  @Nullable
  public String text(String field) {
    Object value = fields.get(field);
    if (value == null || value instanceof String) {
      return (String) value;
    }
    new FieldErrors().add(field, FieldErrors.VALUE_INVALID).throwIfAny();
    return null;
  }

  /** {@link #text}, trimmed: {@code null} also when it is blank. */
  @Nullable
  public String trimmedText(String field) {
    return FieldErrors.trimmed(text(field));
  }

  /**
   * The field as a UUID, or {@code null} when it is absent or {@code null}. Anything else is {@code
   * 400 validation.failed} with {@code value.invalid} for the field.
   */
  @Nullable
  public UUID uuid(String field) {
    FieldErrors errors = new FieldErrors();
    UUID id = errors.uuid(field, text(field));
    errors.throwIfAny();
    return id;
  }

  /**
   * The field as a number, or {@code null} when it is absent or {@code null}. A value of another
   * JSON type is {@code 400 validation.failed} with {@code value.invalid} for the field.
   */
  @Nullable
  public Double number(String field) {
    Object value = fields.get(field);
    if (value == null) {
      return null;
    }
    if (value instanceof Number number) {
      return number.doubleValue();
    }
    new FieldErrors().add(field, FieldErrors.VALUE_INVALID).throwIfAny();
    return null;
  }

  /**
   * The field as a boolean, or {@code null} when it is absent or {@code null}. A value of another
   * JSON type is {@code 400 validation.failed} with {@code value.invalid} for the field.
   */
  @Nullable
  public Boolean bool(String field) {
    Object value = fields.get(field);
    if (value == null || value instanceof Boolean) {
      return (Boolean) value;
    }
    new FieldErrors().add(field, FieldErrors.VALUE_INVALID).throwIfAny();
    return null;
  }
}
