package io.github.aborgatin.familyapp.goals;

import java.util.Locale;

/**
 * How a Goal's progress is counted (GLOSSARY "Progress kind"), fixed when the Goal is created.
 * FROM_HABIT and BY_TASKS are counted from the Habit's Check-ins (ticket #161) and from the Goal's
 * Goal list (ticket #158). The sync writes its name; reads give its lower-case {@link #code}.
 */
public enum ProgressKind {
  NUMBER,
  FROM_HABIT,
  BY_TASKS,
  NONE;

  /** The lower-case code reads give: {@code number}, {@code from_habit}, … */
  public String code() {
    return name().toLowerCase(Locale.ROOT);
  }
}
