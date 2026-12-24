package io.github.aborgatin.familyapp.links.shortcut;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Calls counted in memory per {@code K} over a sliding window, built like {@code
 * mcp.server.ToolCallLimits}. One app instance (ADR-0004), so memory is enough; counters start over
 * after a restart.
 */
final class CallLimit<K> {

  /** Above this many keys, counting one more first drops those whose calls have all expired. */
  private static final int SWEEP_ABOVE = 10_000;

  private final int limit;
  private final Duration window;
  private final Clock clock;
  private final Map<K, Deque<Instant>> calls = new HashMap<>();

  CallLimit(int limit, Duration window, Clock clock) {
    this.limit = limit;
    this.window = window;
    this.clock = clock;
  }

  /** How long {@code key} must wait, or empty while it is under its limit. Counts nothing. */
  synchronized Optional<Duration> retryAfter(K key) {
    Instant now = clock.instant();
    Deque<Instant> times = calls.get(key);
    if (times == null || expire(times, now).size() < limit) {
      return Optional.empty();
    }
    // Calls over the limit are not counted, so the next is allowed once the oldest leaves.
    return Optional.of(Duration.between(now, times.getFirst().plus(window)));
  }

  /**
   * Counts a call of {@code key}'s, or, at its limit, counts nothing and answers how long to wait.
   */
  synchronized Optional<Duration> count(K key) {
    Optional<Duration> wait = retryAfter(key);
    if (wait.isEmpty()) {
      Instant now = clock.instant();
      if (calls.size() > SWEEP_ABOVE) {
        calls.values().removeIf(times -> expire(times, now).isEmpty());
      }
      calls.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(now);
    }
    return wait;
  }

  private Deque<Instant> expire(Deque<Instant> times, Instant now) {
    Instant cutoff = now.minus(window);
    while (!times.isEmpty() && !times.getFirst().isAfter(cutoff)) {
      times.removeFirst();
    }
    return times;
  }
}
