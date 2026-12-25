package io.github.aborgatin.familyapp.text;

import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;

/** Names in the Russian order, as the web app's {@code compareNames} sorts them. */
public final class RussianNames {

  private static final Collator RUSSIAN = Collator.getInstance(Locale.forLanguageTag("ru"));

  /** «ё» with «е»; two names that differ may be equal in it, so ties need an order of their own. */
  public static final Comparator<String> IN_ORDER = RUSSIAN::compare;

  private RussianNames() {}
}
