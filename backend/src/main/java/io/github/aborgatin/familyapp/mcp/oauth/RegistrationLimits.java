package io.github.aborgatin.familyapp.mcp.oauth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Client registrations counted in memory per client IP over a sliding window (spec #167 "Auth"),
 * built like the failed-login counter ({@code family.auth.LoginLimits}): registration is open to
 * anyone, so one address may not fill the table. Every attempt counts, refused ones too. One app
 * instance (ADR-0004), so memory is enough; counters start over after a restart.
 *
 * <p>Settings: {@code ASSISTANTS_REGISTRATION_LIMIT_PER_IP} (default 20) and {@code
 * ASSISTANTS_REGISTRATION_LIMIT_WINDOW} (1h).
 */
@Component
class RegistrationLimits {

  /** Above this many addresses, a new attempt first drops those whose attempts all expired. */
  private static final int SWEEP_ABOVE = 10_000;

  private final Clock clock;
  private final int limit;
  private final Duration window;
  private final Map<String, Deque<Instant>> attempts = new HashMap<>();

  RegistrationLimits(
      @Value("${assistants.registration-limit-per-ip}") int limit,
      @Value("${assistants.registration-limit-window}") Duration window,
      Clock clock) {
    this.limit = limit;
    this.window = window;
    this.clock = clock;
  }

  /**
   * Counts an attempt from this IP, or, when the IP is over its limit, counts nothing and answers
   * how long until it may try again.
   */
  synchronized Optional<Duration> attempt(String ip) {
    Instant now = clock.instant();
    if (attempts.size() > SWEEP_ABOVE) {
      attempts.values().removeIf(times -> expire(times, now).isEmpty());
    }
    Deque<Instant> times = expire(attempts.computeIfAbsent(ip, key -> new ArrayDeque<>()), now);
    if (times.size() >= limit) {
      // Allowed again once enough attempts have left the window to get below the limit.
      Iterator<Instant> oldestFirst = times.iterator();
      Instant blocking = oldestFirst.next();
      for (int i = 0; i < times.size() - limit; i++) {
        blocking = oldestFirst.next();
      }
      return Optional.of(Duration.between(now, blocking.plus(window)));
    }
    times.addLast(now);
    return Optional.empty();
  }

  private Deque<Instant> expire(Deque<Instant> times, Instant now) {
    Instant cutoff = now.minus(window);
    while (!times.isEmpty() && !times.peekFirst().isAfter(cutoff)) {
      times.removeFirst();
    }
    return times;
  }
}
