package io.github.aborgatin.familyapp.links;

import java.time.Duration;
import java.util.List;

/**
 * How often a Link's page is asked for, for its preview or to be kept, and the video of its post:
 * again after a pause.
 */
final class PageTries {

  /** How long after each attempt but the last one that failed the next one is due. */
  private static final List<Duration> PAUSES = List.of(Duration.ofMinutes(1), Duration.ofHours(1));

  static final int MAX = PAUSES.size() + 1;

  private PageTries() {}

  /** Whether the attempt that follows {@code before} others is the last. */
  static boolean isLast(int before) {
    return before + 1 >= MAX;
  }

  /** Whether {@code before} attempts were all there are. */
  static boolean isOver(int before) {
    return before >= MAX;
  }

  /** The pause after the attempt that follows {@code before} others; the longest from then on. */
  static Duration pauseAfter(int before) {
    return PAUSES.get(Math.min(before, PAUSES.size() - 1));
  }
}
