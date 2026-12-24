package io.github.aborgatin.familyapp.links;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Does one piece of work over and over on a thread of its own, which doesn't keep the app from
 * ending. A run that throws is logged, and the next comes all the same.
 */
final class BackgroundLoop {

  private static final Logger log = LoggerFactory.getLogger(BackgroundLoop.class);

  private final String name;
  private final Runnable work;
  private final ScheduledExecutorService thread;
  private volatile boolean stopped;

  /** {@code name}: the thread's, and the log's. */
  BackgroundLoop(String name, Runnable work) {
    this.name = name;
    this.work = work;
    this.thread =
        Executors.newSingleThreadScheduledExecutor(
            runnable -> {
              Thread daemon = new Thread(runnable, name);
              daemon.setDaemon(true);
              return daemon;
            });
  }

  void start(Duration first, Duration pause) {
    var unused =
        thread.scheduleWithFixedDelay(
            this::run, first.toSeconds(), pause.toSeconds(), TimeUnit.SECONDS);
  }

  /** One run more, as soon as the thread is free. */
  void runSoon() {
    if (!stopped) {
      thread.execute(this::run);
    }
  }

  /** Interrupts the run under way, and begins no other. */
  void stop() {
    stopped = true;
    thread.shutdownNow();
  }

  boolean stopped() {
    return stopped;
  }

  private void run() {
    try {
      work.run();
    } catch (RuntimeException e) { // Thrown on, it would end the schedule.
      if (!stopped) {
        log.warn("The run of {} broke off", name, e);
      }
    }
  }
}
