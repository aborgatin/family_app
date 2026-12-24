package io.github.aborgatin.familyapp.icon;

import io.github.aborgatin.familyapp.error.ApiException;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;

/**
 * The fixed set the icon of a List or a Folder is chosen from (spec #13 "Icon set", ticket #212;
 * #262): the pictures and the nine colours, by code. Code, not Family data, like the Child color
 * palette; the web app's {@code web/src/shared/ui/iconSet.ts} holds the same codes in picker order,
 * and its {@code iconSet.test.ts} fails when the two differ.
 */
public final class IconSet {

  /** The pictures: тележка, таблетка, гора, подарок, чек-лист … календарь, лампочка. */
  private static final Set<String> PICTURES =
      Set.of(
          "cart",
          "pill",
          "mountain",
          "gift",
          "listChecks",
          "book",
          "bookmark",
          "dice",
          "home",
          "baby",
          "car",
          "plane",
          "luggage",
          "tree",
          "tools",
          "paw",
          "heart",
          "star",
          "music",
          "sport",
          "clothes",
          "flower",
          "coffee",
          "cake",
          "toy",
          "money",
          "work",
          "study",
          "calendar",
          "lightbulb");

  /** The nine icon colours, each a token pair of the web app's theme. */
  private static final Set<String> COLORS =
      Set.of("red", "orange", "green", "teal", "blue", "indigo", "purple", "pink", "grey");

  private IconSet() {}

  /**
   * The picture code an operation's {@code field} carries, {@code null} for none; {@code
   * invalidCode} (400) with the field in params when it is not one of the pictures.
   */
  @Nullable
  public static String picture(String field, @Nullable String code, String invalidCode) {
    return known(PICTURES, field, code, invalidCode);
  }

  /** The colour code an operation's {@code field} carries, the same way. */
  @Nullable
  public static String color(String field, @Nullable String code, String invalidCode) {
    return known(COLORS, field, code, invalidCode);
  }

  @Nullable
  private static String known(
      Set<String> codes, String field, @Nullable String code, String invalidCode) {
    if (code != null && !codes.contains(code)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, invalidCode, Map.of("field", field));
    }
    return code;
  }
}
