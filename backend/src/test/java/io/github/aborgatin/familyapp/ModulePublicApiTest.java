package io.github.aborgatin.familyapp;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

/**
 * A module's {@code package-info.java} lists its public API (CODING_STANDARDS M1): every public
 * top-level type of its root package, by name, as {@code {@link X}} or {@code {@code X}}. Without
 * this the lists fall behind the code (#115).
 */
class ModulePublicApiTest {

  private static final Path SOURCES = Path.of("src/main/java");

  private final JavaClasses main =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("io.github.aborgatin.familyapp");

  /** The application modules by the name of their root package. */
  private final Map<String, ApplicationModule> modules =
      ApplicationModules.of(FamilyAppApplication.class).stream()
          .collect(
              Collectors.toMap(module -> module.getBasePackage().getName(), Function.identity()));

  @Test
  void everyPublicTypeOfAModuleIsNamedInItsPackageInfo() {
    classes()
        .that()
        .arePublic()
        .and()
        .areTopLevelClasses()
        .and(
            describe(
                "are in a module's root package",
                type -> modules.containsKey(type.getPackageName())))
        .should(beNamedInThePackageInfo())
        .because("a module's package-info lists its public API (backend.md \"Modules\")")
        .check(main);
  }

  private ArchCondition<JavaClass> beNamedInThePackageInfo() {
    return new ArchCondition<>("be named in their module's package-info.java") {
      @Override
      public void check(JavaClass type, ConditionEvents events) {
        if (!isNamed(type, packageInfoText(type.getPackageName()))) {
          events.add(
              SimpleConditionEvent.violated(
                  type,
                  "module %s: package-info.java does not name the public type %s"
                      .formatted(
                          modules.get(type.getPackageName()).getIdentifier(),
                          type.getSimpleName())));
        }
      }
    };
  }

  /**
   * Whether the package-info has the type in a tag, by its simple or full name: {@code {@code X}},
   * {@code {@link X}}, {@code {@link X#member}} or {@code {@link X label}}.
   */
  private static boolean isNamed(JavaClass type, String packageInfo) {
    String name =
        "(?:%s\\.)?%s"
            .formatted(Pattern.quote(type.getPackageName()), Pattern.quote(type.getSimpleName()));
    return Pattern.compile("\\{@(?:code\\s+%1$s\\s*}|link\\s+%1$s[\\s#}])".formatted(name))
        .matcher(packageInfo)
        .find();
  }

  /** The package-info file without the {@code *} its Javadoc lines start with; empty if missing. */
  private static String packageInfoText(String packageName) {
    Path file = SOURCES.resolve(packageName.replace('.', '/')).resolve("package-info.java");
    try {
      return Files.exists(file) ? Files.readString(file).replaceAll("(?m)^\\s*\\*(?!/)", "") : "";
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
