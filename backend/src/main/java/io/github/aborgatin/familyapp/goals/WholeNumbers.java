package io.github.aborgatin.familyapp.goals;

/** Numbers pushed as JSON numbers that must be whole: a rating, a year, a count. */
final class WholeNumbers {

  private WholeNumbers() {}

  /** Whether {@code value} has no fraction (1.0 is whole, 1.5 is not). */
  static boolean isWhole(double value) {
    return value == Math.rint(value);
  }
}
