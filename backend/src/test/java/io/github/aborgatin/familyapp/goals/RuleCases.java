package io.github.aborgatin.familyapp.goals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.provider.Arguments;

/**
 * The web's case files of the Goals rules (spec #167 "Java ports"), {@code
 * web/src/features/goals/cases/*.json}, which the build copies to {@code goals/cases/} on the test
 * classpath: each case named as on the web side.
 */
final class RuleCases {

  /** How close a percentage must be: the web compares to 9 decimal places too. */
  static final double PRECISION = 1e-9;

  private static final ObjectMapper json = new ObjectMapper();

  private RuleCases() {}

  /** The cases of {@code group} in {@code file}, each as (name, case). */
  static Stream<Arguments> of(String file, String group) {
    try (InputStream in = RuleCases.class.getResourceAsStream("/goals/cases/" + file)) {
      if (in == null) {
        throw new IllegalStateException("no case file " + file + " on the test classpath");
      }
      JsonNode cases = json.readTree(in).path(group);
      if (!cases.isArray() || cases.isEmpty()) {
        throw new IllegalStateException("no cases " + group + " in " + file);
      }
      List<Arguments> all = new ArrayList<>();
      cases.forEach(node -> all.add(Arguments.of(node.path("name").asText(), node)));
      return all.stream();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static LocalDate day(JsonNode node) {
    return LocalDate.parse(node.asText());
  }

  static List<LocalDate> days(JsonNode node) {
    List<LocalDate> days = new ArrayList<>();
    node.forEach(day -> days.add(day(day)));
    return days;
  }
}
