package io.github.aborgatin.familyapp.family.member;

import io.github.aborgatin.familyapp.error.FieldErrors;
import java.util.Map;
import org.springframework.lang.Nullable;

/**
 * A change to a Member's own profile, {@code PATCH /api/members/me}: {@code {displayName?,
 * grammaticalGender?, notificationsEnabled?, developer?}}. Only the fields sent are changed; a
 * field sent as {@code null} or blank is {@code required}. A {@code null} component here means "not
 * sent, leave as is".
 */
public record ProfileChange(
    @Nullable String displayName,
    @Nullable GrammaticalGender grammaticalGender,
    @Nullable Boolean notificationsEnabled,
    @Nullable Boolean developer) {

  private static final String DISPLAY_NAME = "displayName";
  private static final String GRAMMATICAL_GENDER = "grammaticalGender";
  private static final String NOTIFICATIONS_ENABLED = "notificationsEnabled";
  private static final String DEVELOPER = "developer";

  /**
   * Validates the request body (a JSON object read as a map, so an absent field can be told apart
   * from one sent as {@code null}), or throws {@code 400 validation.failed}.
   */
  public static ProfileChange fromBody(Map<String, ?> body) {
    FieldErrors errors = new FieldErrors();
    String displayName = null;
    GrammaticalGender gender = null;
    Boolean notificationsEnabled = null;
    Boolean developer = null;
    if (body.containsKey(DISPLAY_NAME) && isText(DISPLAY_NAME, body, errors)) {
      displayName =
          RegistrationRequest.checkDisplayName(
              DISPLAY_NAME, (String) body.get(DISPLAY_NAME), errors);
    }
    if (body.containsKey(GRAMMATICAL_GENDER) && isText(GRAMMATICAL_GENDER, body, errors)) {
      gender =
          errors.requiredChoice(
              GRAMMATICAL_GENDER,
              (String) body.get(GRAMMATICAL_GENDER),
              GrammaticalGender.values());
    }
    if (body.containsKey(NOTIFICATIONS_ENABLED)) {
      notificationsEnabled =
          errors.requiredBoolean(NOTIFICATIONS_ENABLED, body.get(NOTIFICATIONS_ENABLED));
    }
    if (body.containsKey(DEVELOPER)) {
      developer = errors.requiredBoolean(DEVELOPER, body.get(DEVELOPER));
    }
    errors.throwIfAny();
    return new ProfileChange(displayName, gender, notificationsEnabled, developer);
  }

  /** A string or null; any other JSON type (number, object, …) is {@code value.invalid}. */
  private static boolean isText(String field, Map<String, ?> body, FieldErrors errors) {
    Object value = body.get(field);
    if (value == null || value instanceof String) {
      return true;
    }
    errors.add(field, FieldErrors.VALUE_INVALID);
    return false;
  }
}
