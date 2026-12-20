package io.github.aborgatin.familyapp;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

/** Module structure (spec #5, seam 1b; CODING_STANDARDS M1/M2). */
class ModularityTest {

  private final ApplicationModules modules = ApplicationModules.of(FamilyAppApplication.class);

  @Test
  void modulesHaveNoCyclesAndUseOnlyEachOthersPublicApi() {
    modules.verify();
  }

  @Test
  void familyIsATopLevelModule() {
    assertThat(modules.stream().map(ApplicationModule::getBasePackage))
        .extracting(pkg -> pkg.getName())
        .contains("io.github.aborgatin.familyapp.family");
  }

  @Test
  void listsDoesNotDependOnGoalsWhileGoalsUsesLists() {
    // Spec #151: the Goal list lives in lists, which asks goals only through its own interface.
    assertThat(dependsOn("lists", "goals")).isFalse();
    assertThat(dependsOn("goals", "lists")).isTrue();
  }

  @Test
  void nothingDependsOnMcp() {
    // Spec #167: Assistants are a leaf; other modules never call into them.
    assertThat(modules.stream().map(ApplicationModule::getIdentifier))
        .extracting(Object::toString)
        .filteredOn(module -> !module.equals("mcp"))
        .filteredOn(module -> dependsOn(module, "mcp"))
        .isEmpty();
    assertThat(dependsOn("mcp", "family")).isTrue();
  }

  @Test
  void mcpReadsListsAndTheFamilyOnlyThroughTheirPublicApi() {
    // Spec #167: an Assistant's reads go through lists.Lists and family's public types. The
    // dependencies are there, and none of mcp's reaches into another module's internals.
    assertThat(dependsOn("mcp", "lists")).isTrue();
    ApplicationModule mcp = modules.getModuleByName("mcp").orElseThrow();
    assertThat(mcp.detectDependencies(modules).getMessages()).isEmpty();
  }

  private boolean dependsOn(String module, String other) {
    return modules
        .getModuleByName(module)
        .orElseThrow()
        .getAllDependencies(modules)
        .containsModuleNamed(other);
  }
}
