package io.github.aborgatin.familyapp.notifications;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import io.github.aborgatin.familyapp.ideas.IdeaStatus;
import io.github.aborgatin.familyapp.lists.ListKind;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * The push payload examples ({@link PushPayloadExamplesTest}) leave nothing the server sends out:
 * every payload record and every value of the codes the service worker words has an example.
 */
class PushPayloadExamplesCoverageTest {

  /** A payload record is named after its type: {@code MonthReminderPayload}, monthReminder. */
  @Test
  void everyPayloadRecordHasAnExample() {
    Set<String> types =
        new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("io.github.aborgatin.familyapp")
                .stream()
                .filter(JavaClass::isRecord)
                .map(JavaClass::getSimpleName)
                .filter(name -> name.endsWith("Payload"))
                .map(name -> name.substring(0, name.length() - "Payload".length()))
                .map(name -> name.substring(0, 1).toLowerCase(Locale.ROOT) + name.substring(1))
                .collect(Collectors.toSet());

    assertThat(types).contains("notification");
    assertThat(valuesOf("type")).isEqualTo(types);
  }

  @Test
  void everyListKindHasAnExample() {
    assertThat(valuesOf("listKind"))
        .isEqualTo(Arrays.stream(ListKind.values()).map(Enum::name).collect(Collectors.toSet()));
  }

  @Test
  void everyIdeaStatusAnIdeaIsMovedToHasAnExample() {
    assertThat(valuesOf("status"))
        .isEqualTo(
            Arrays.stream(IdeaStatus.values())
                // Never pushed as a status: the declining comment tells of it.
                .filter(status -> status != IdeaStatus.DECLINED)
                .map(IdeaStatus::wire)
                .collect(Collectors.toSet()));
  }

  /** The values the examples have in this field. */
  private static Set<String> valuesOf(String field) {
    List<JsonNode> examples =
        PushPayloadExamplesTest.examples().map(PushPayloadExamplesTest::example).toList();
    return examples.stream()
        .filter(example -> example.has(field))
        .map(example -> example.get(field).asText())
        .collect(Collectors.toSet());
  }
}
