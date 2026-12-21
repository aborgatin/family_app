package io.github.aborgatin.familyapp.lists.list;

import java.util.Set;

/**
 * The fixed sets a List icon is chosen from (spec #13 "Icon set", ticket #212): the pictures and
 * the nine icon colours, by code. Code, not Family data, like the Child color palette; the web
 * app's {@code web/src/features/lists/listIconSets.ts} holds the same codes in picker order, and
 * its {@code listIconSets.test.ts} fails when the two differ.
 */
final class ListIcons {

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

  private ListIcons() {}

  /** Whether {@code code} is one of the pictures. */
  static boolean isPicture(String code) {
    return PICTURES.contains(code);
  }

  /** Whether {@code code} is one of the icon colours. */
  static boolean isColor(String code) {
    return COLORS.contains(code);
  }
}
