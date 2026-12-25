package io.github.aborgatin.familyapp;

import java.time.ZoneId;
import java.util.TimeZone;

/**
 * The installation's time zone in a test: {@code TZ} sets the JVM's default one (deployment.md).
 */
public final class InstallationZone {

  private InstallationZone() {}

  /** What a test does in another zone. */
  @FunctionalInterface
  public interface Steps {
    void run() throws Exception;
  }

  /** Runs {@code steps} with the installation in {@code zone}, then puts its own zone back. */
  public static void in(ZoneId zone, Steps steps) throws Exception {
    TimeZone own = TimeZone.getDefault();
    TimeZone.setDefault(TimeZone.getTimeZone(zone));
    try {
      steps.run();
    } finally {
      TimeZone.setDefault(own);
    }
  }
}
