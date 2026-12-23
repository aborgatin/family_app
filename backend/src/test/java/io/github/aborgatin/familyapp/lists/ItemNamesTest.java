package io.github.aborgatin.familyapp.lists;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.aborgatin.familyapp.RuleCases;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The one rule for comparing Ingredient names (#255), on the web's cases ({@code
 * ingredientNames.test.ts} runs the same file).
 */
class ItemNamesTest {

  static final String CASES = "shared/cases/ingredientNames.json";

  static Stream<Arguments> same() {
    return RuleCases.of(CASES, "same");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void same(String name, JsonNode c) {
    assertThat(key(c, "one")).isEqualTo(key(c, "other"));
  }

  static Stream<Arguments> different() {
    return RuleCases.of(CASES, "different");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void different(String name, JsonNode c) {
    assertThat(key(c, "one")).isNotEqualTo(key(c, "other"));
  }

  private static String key(JsonNode c, String field) {
    return ItemNames.key(c.path(field).asText());
  }
}
