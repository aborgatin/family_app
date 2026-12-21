package io.github.aborgatin.familyapp.goals;

import java.util.Locale;

/**
 * The Goal status (GLOSSARY). The sync writes its name; reads give its lower-case {@link #code}.
 */
public enum GoalStatus {
  ACTIVE,
  PAUSED,
  ACHIEVED,
  DROPPED;

  /** The lower-case code reads give: {@code active}, {@code achieved}, … */
  public String code() {
    return name().toLowerCase(Locale.ROOT);
  }
}
