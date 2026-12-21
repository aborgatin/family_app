package io.github.aborgatin.familyapp.mcp.server;

import java.util.Locale;

/**
 * How the write tools find a duplicate by name (a list, an item, a category, a Goal, a Habit): the
 * name trimmed, ignoring case.
 */
final class Names {

  private Names() {}

  /** A name as duplicates are found: trimmed, ignoring case. */
  static String key(String name) {
    return name.trim().toLowerCase(Locale.ROOT);
  }

  /** Whether two names are the same, trimmed and ignoring case. */
  static boolean same(String a, String b) {
    return key(a).equals(key(b));
  }
}
