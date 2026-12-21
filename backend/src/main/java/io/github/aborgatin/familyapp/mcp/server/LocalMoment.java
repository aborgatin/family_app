package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.time.InstallationTime;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A moment as the read tools give it (an Item's Done, an Idea's creation, a comment): {@code date}
 * ({@code YYYY-MM-DD}) and {@code time} ({@code HH:mm}) in the installation's time zone, as the app
 * writes them.
 */
final class LocalMoment {

  private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

  private LocalMoment() {}

  /** {@code {date, time}} of the moment. */
  static Map<String, Object> of(Instant at) {
    LocalDateTime local = InstallationTime.at(at);
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("date", local.toLocalDate().toString());
    answer.put("time", HH_MM.format(local));
    return answer;
  }
}
