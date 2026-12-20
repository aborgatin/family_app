package io.github.aborgatin.familyapp.goals;

import java.time.LocalDate;

/**
 * The Year marker (GLOSSARY): how far through a Goal's year we are, in percent. The server's port
 * of the web's {@code yearMarker} ({@code web/src/features/goals/goalRules.ts}, spec #167 "Java
 * ports"); both run {@code web/src/features/goals/cases/yearMarker.json}.
 */
final class YearMarker {

  private YearMarker() {}

  /**
   * For the current year the day of the year over the days in it, a past year 100, a later one 0;
   * {@code today} is the installation's day.
   */
  static double percent(int year, LocalDate today) {
    if (year < today.getYear()) {
      return 100;
    }
    if (year > today.getYear()) {
      return 0;
    }
    return (100.0 * today.getDayOfYear()) / today.lengthOfYear();
  }
}
