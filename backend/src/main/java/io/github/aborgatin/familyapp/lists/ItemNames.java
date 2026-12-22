package io.github.aborgatin.familyapp.lists;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The one rule for comparing the names of Items and of a Recipe's Ingredients (spec #218), as the
 * web's {@code ingredientKey} ({@code shared/ingredientNames.ts}) has it: both run the cases of
 * {@code web/src/shared/cases/ingredientNames.json}.
 */
public final class ItemNames {

  /** The spaces JavaScript's {@code trim()} takes off, no-break ones included. */
  private static final Pattern SPACES_AROUND =
      Pattern.compile("^[\\s\\x0B\\p{Z}\\uFEFF]+|[\\s\\x0B\\p{Z}\\uFEFF]+$");

  private ItemNames() {}

  /** Two names are the same when their keys are: it ignores case, spaces around and ё/е. */
  public static String key(String name) {
    // NFC: ё may come as е with a combining diaeresis.
    String composed = Normalizer.normalize(name, Normalizer.Form.NFC);
    return SPACES_AROUND
        .matcher(composed)
        .replaceAll("")
        .toLowerCase(Locale.ROOT)
        .replace('\u0451', '\u0435');
  }
}
