package io.github.aborgatin.familyapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.Iterator;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.springframework.lang.Nullable;

/** The events of one open SSE connection, read on a background thread as they arrive. */
public final class EventStream {

  private static final String END = "\u0000end";

  private final BlockingQueue<String> received = new LinkedBlockingQueue<>();
  private final Stream<String> lines;

  private EventStream(Stream<String> lines) {
    this.lines = lines;
  }

  public static EventStream open(HttpDevice device, String path) throws Exception {
    HttpResponse<Stream<String>> response = device.openLines(path);
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Content-Type").orElse(""))
        .startsWith("text/event-stream");
    EventStream stream = new EventStream(response.body());
    Thread reader = new Thread(stream::read, "sse-reader");
    reader.setDaemon(true);
    reader.start();
    return stream;
  }

  /**
   * Queues {@code changed:<data>} per event, {@code comment:<text>} per comment, and END when the
   * server ends the response.
   */
  private void read() {
    String event = "message";
    StringBuilder data = new StringBuilder();
    try {
      for (Iterator<String> it = lines.iterator(); it.hasNext(); ) {
        String line = it.next();
        if (line.isEmpty()) {
          if (!data.isEmpty()) {
            received.add(event + ":" + data);
          }
          event = "message";
          data.setLength(0);
        } else if (line.startsWith(":")) {
          received.add("comment:" + line.substring(1));
        } else if (line.startsWith("event:")) {
          event = line.substring("event:".length()).trim();
        } else if (line.startsWith("data:")) {
          data.append(line.substring("data:".length()).trim());
        }
      }
    } catch (RuntimeException closed) {
      // The test closed the stream.
    }
    received.add(END);
  }

  /** The data of the next event, which must be a {@code changed} event. */
  public String nextChanged() throws InterruptedException {
    String next = nextSkippingComments();
    assertThat(next).as("next event").startsWith("changed:");
    return next.substring("changed:".length());
  }

  @Nullable
  public String nextComment() throws InterruptedException {
    String next = received.poll(5, TimeUnit.SECONDS);
    assertThat(next).as("next comment").isNotNull().startsWith("comment:");
    return next;
  }

  public boolean endsWithinSeconds(int seconds) throws InterruptedException {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
    for (; ; ) {
      String next = received.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
      if (next == null) {
        return false;
      }
      if (next.equals(END)) {
        return true;
      }
    }
  }

  private String nextSkippingComments() throws InterruptedException {
    for (; ; ) {
      String next = received.poll(5, TimeUnit.SECONDS);
      assertThat(next).as("an event within 5 s").isNotNull().isNotEqualTo(END);
      if (!next.startsWith("comment:")) {
        return next;
      }
    }
  }

  public void close() {
    lines.close();
  }
}
