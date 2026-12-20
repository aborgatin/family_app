package io.github.aborgatin.familyapp.mcp;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Write;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Spec #167 "Limits": {@code undo_import} is the only delete in MCP (ticket #180). A delete reaches
 * the app only as a {@code sync.Writes} push of a {@link Write} whose operation is {@code DELETE}:
 * made by {@link Write#delete}, or by naming {@link Operation.Type#DELETE}. Only {@code ImportUndo}
 * in {@code mcp} does either; {@code McpUndoImportTest} tests what it deletes, and {@code
 * McpWriteToolsTest} that no tool is named for deleting or removing.
 */
class McpHasNoOtherDeleteTest {

  private final JavaClasses mcp =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("io.github.aborgatin.familyapp.mcp");

  @Test
  void onlyImportUndoMakesADeleteWrite() {
    noClasses()
        .that()
        .doNotHaveSimpleName("ImportUndo")
        .should()
        .callMethod(Write.class, "delete", String.class, UUID.class)
        .orShould()
        .accessField(Operation.Type.class, "DELETE")
        .because("undo_import is the only delete in MCP (spec #167 \"Limits\")")
        .check(mcp);
  }
}
