package io.github.aborgatin.familyapp;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * A clock a test sets, in place of the app's one {@code Clock} bean ({@code TimeConfig}): every
 * service reads time from it. Import {@link Config} and autowire the {@code TestClock}:
 *
 * <pre>{@code
 * @Import({PostgresTestcontainer.class, TestClock.Config.class})
 * class SomeTest {
 *   @Autowired TestClock clock;
 *   ... clock.setToday(LocalDate.of(2026, 3, 10)); // noon of that day in the JVM's zone
 * }
 * }</pre>
 *
 * <p>The test context is cached apart from the ones without it. Sessions and the database keep
 * their own clocks.
 */
public final class TestClock extends Clock {

  // Shared by this clock and every view of it in another zone (withZone).
  private final AtomicReference<Instant> now;
  private final ZoneId zone;

  private TestClock(AtomicReference<Instant> now, ZoneId zone) {
    this.now = now;
    this.zone = zone;
  }

  /** Moves the clock to this instant. */
  public void set(Instant instant) {
    now.set(instant);
  }

  /** The moment of this day at {@code time} ({@code 09:00}) in the clock's zone, to set it to. */
  public Instant at(LocalDate day, String time) {
    return day.atTime(LocalTime.parse(time)).atZone(zone).toInstant();
  }

  /** Moves the clock on by this much. */
  public void later(Duration duration) {
    now.updateAndGet(instant -> instant.plus(duration));
  }

  /**
   * Moves the clock on a minute at a time up to {@code until}, running {@code step} at each minute,
   * as the scheduler does.
   */
  public void everyMinuteUntil(Instant until, Runnable step) {
    while (instant().isBefore(until)) {
      Instant next = instant().plus(Duration.ofMinutes(1));
      set(next.isAfter(until) ? until : next);
      step.run();
    }
  }

  /**
   * Moves the clock to noon of this day in its zone, far from either midnight, and returns the day.
   */
  public LocalDate setToday(LocalDate day) {
    now.set(day.atTime(LocalTime.NOON).atZone(zone).toInstant());
    return day;
  }

  @Override
  public Instant instant() {
    return now.get();
  }

  /** The JVM's default zone (the installation's, where the services count today), or withZone's. */
  @Override
  public ZoneId getZone() {
    return zone;
  }

  /** The same clock seen from another zone: it follows every later {@link #set}. */
  @Override
  public Clock withZone(ZoneId otherZone) {
    return new TestClock(now, otherZone);
  }

  /** Puts a {@code TestClock} in the context, in place of the app's {@code Clock}. */
  @TestConfiguration(proxyBeanMethods = false)
  public static class Config {

    @Bean
    @Primary
    TestClock testClock() {
      return new TestClock(
          new AtomicReference<>(Instant.parse("2026-01-01T12:00:00Z")), ZoneId.systemDefault());
    }
  }
}
