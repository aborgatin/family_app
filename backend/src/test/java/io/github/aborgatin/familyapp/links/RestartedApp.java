package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.HttpDevice;
import io.github.aborgatin.familyapp.TestClock;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;

/**
 * The whole app reading Links' pages, stopped and started again on the same database, by a {@link
 * TestClock}. A test gives each run its sites, a configuration of its own.
 */
final class RestartedApp {

  /** The time of the first run, until the test moves it on. */
  static final Instant START = Instant.parse("2026-12-22T10:00:00Z");

  private RestartedApp() {}

  /** The app was stopped for a day: the clock says so before it reads the pages due. */
  @TestConfiguration(proxyBeanMethods = false)
  static class DayLater {

    @Bean
    Instant movedOn(TestClock clock) {
      clock.set(START.plusSeconds(86_400));
      return clock.instant();
    }
  }

  static ConfigurableApplicationContext firstRun(
      JdbcConnectionDetails postgres, Class<?>... testConfigurations) {
    ConfigurableApplicationContext app = start(postgres, Stream.of(testConfigurations));
    app.getBean(TestClock.class).set(START);
    return app;
  }

  static ConfigurableApplicationContext runADayLater(
      JdbcConnectionDetails postgres, Class<?>... testConfigurations) {
    return start(postgres, Stream.concat(Stream.of(DayLater.class), Stream.of(testConfigurations)));
  }

  private static ConfigurableApplicationContext start(
      JdbcConnectionDetails postgres, Stream<Class<?>> testConfigurations) {
    return HttpDevice.startApp(
        postgres,
        List.of("--links.previews.enabled=true"),
        Stream.concat(Stream.of(TestClock.Config.class), testConfigurations)
            .toArray(Class<?>[]::new));
  }
}
