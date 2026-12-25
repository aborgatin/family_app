package io.github.aborgatin.familyapp.lessons;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.github.aborgatin.familyapp.RuleCases;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The server's copy of the counting rule and of «Due a Payment» (spec #330, ADR-0017) against the
 * web's own case files, the examples and the random Courses, so both sides give the same count,
 * Lessons and due answer. What a case leaves out is said in the file's {@code _about}. A field of a
 * Course that the server doesn't know fails the case instead of being passed over.
 */
class LessonsRuleCasesTest {

  /** Writes a Lesson as the file does: without what isn't so ({@code null} and {@code false}). */
  private static final ObjectMapper json =
      JsonMapper.builder()
          .addModule(new JavaTimeModule())
          .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
          .build();

  private static final ObjectMapper answers =
      json.copy().setDefaultPropertyInclusion(JsonInclude.Include.NON_DEFAULT);

  static Stream<Arguments> cases() {
    return Stream.of("courseLessons.json", "courseLessonsRandom.json")
        .flatMap(file -> RuleCases.of("lessons/cases/" + file, "cases"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void cases(String name, JsonNode c) throws Exception {
    CourseStanding standing =
        LessonsRule.standing(records(c.path("course")), RuleCases.day(c.path("today")));

    ObjectNode answered = json.createObjectNode();
    answered.put("left", standing.left());
    answered.put("due", standing.due());
    answered.set("next", answers.valueToTree(standing.next()));
    answered.set("past", answers.valueToTree(standing.past()));
    JsonNode expected = c.path("expected");
    ObjectNode asked = json.createObjectNode();
    expected.fieldNames().forEachRemaining(answer -> asked.set(answer, answered.get(answer)));
    assertThat(asked).isNotEmpty().isEqualTo(expected);
  }

  private static CourseRecords records(JsonNode course) throws Exception {
    ObjectNode all = json.createObjectNode().put("dueAt", "FIRST_UNPAID");
    for (String records : List.of("payments", "breaks", "changes")) {
      all.putArray(records);
    }
    all.setAll((ObjectNode) course);
    return json.treeToValue(all, CourseRecords.class);
  }
}
