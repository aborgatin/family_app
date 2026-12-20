package io.github.aborgatin.familyapp.mcp.server;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Tool calls counted in memory per Member over a sliding minute, over all their Assistants (spec
 * #167 "Limits": 120 a minute, then {@code mcp.rate_limited}). Built like {@code
 * mcp.oauth.RegistrationLimits}; a refused call counts nothing. One app instance (ADR-0004), so
 * memory is enough; counters start over after a restart.
 */
@Component
class ToolCallLimits {

  static final int LIMIT = 120;
  static final Duration WINDOW = Duration.ofMinutes(1);

  private final Clock clock;
  private final Map<UUID, Deque<Instant>> calls = new HashMap<>();

  ToolCallLimits(Clock clock) {
    this.clock = clock;
  }

  /**
   * Counts a call of this Member's, or, when they are at their limit, counts nothing and answers
   * how long until they may call again.
   */
  synchronized Optional<Duration> call(UUID memberId) {
    Instant now = clock.instant();
    Instant cutoff = now.minus(WINDOW);
    calls.values().forEach(times -> expire(times, cutoff));
    calls.values().removeIf(Deque::isEmpty);
    Deque<Instant> times = calls.computeIfAbsent(memberId, id -> new ArrayDeque<>());
    if (times.size() >= LIMIT) {
      // The window holds exactly LIMIT calls: the next is allowed once the oldest leaves it.
      return Optional.of(Duration.between(now, times.peekFirst().plus(WINDOW)));
    }
    times.addLast(now);
    return Optional.empty();
  }

  private static void expire(Deque<Instant> times, Instant cutoff) {
    while (!times.isEmpty() && !times.peekFirst().isAfter(cutoff)) {
      times.removeFirst();
    }
  }
}
