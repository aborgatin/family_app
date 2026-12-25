package io.github.aborgatin.familyapp;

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
 * The web's case files of rules the server has too, which the build copies to the test classpath:
 * the Goals rules (spec #167 "Java ports"), {@code web/src/features/goals/cases/*.json}, to {@code
 * goals/cases/}, the Lessons rule (spec #330), {@code web/src/features/lessons/cases/*.json}, to
 * {@code lessons/cases/}, and the Recipes rules (spec #218: comparing Ingredient names, what goes
 * on a Shopping list, finding a Recipe), a Link's texts from its page (spec #279) and finding a
 * Link (#316), {@code web/src/shared/cases/*.json}, to {@code shared/cases/}. Each case is named as
 * on the web side.
 */
public final class RuleCases {

  /** How close a percentage must be: the web compares to 9 decimal places too. */
  public static final double PRECISION = 1e-9;

  private static final ObjectMapper json = new ObjectMapper();

  private RuleCases() {}

  /** The cases of {@code group} in the classpath file {@code path}, each as (name, case). */
  public static Stream<Arguments> of(String path, String group) {
    try (InputStream in = RuleCases.class.getResourceAsStream("/" + path)) {
      if (in == null) {
        throw new IllegalStateException("no case file " + path + " on the test classpath");
      }
      JsonNode cases = json.readTree(in).path(group);
      if (!cases.isArray() || cases.isEmpty()) {
        throw new IllegalStateException("no cases " + group + " in " + path);
      }
      List<Arguments> all = new ArrayList<>();
      cases.forEach(node -> all.add(Arguments.of(node.path("name").asText(), node)));
      return all.stream();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public static LocalDate day(JsonNode node) {
    return LocalDate.parse(node.asText());
  }

  public static List<LocalDate> days(JsonNode node) {
    List<LocalDate> days = new ArrayList<>();
    node.forEach(day -> days.add(day(day)));
    return days;
  }
}
