package io.github.aborgatin.familyapp;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Configuration;

/**
 * JSON is read and written with Spring Boot's {@code ObjectMapper} bean, taken by injection, so
 * every class shares its modules and settings (dates, Java time); a mapper of its own is made only
 * in a {@code @Configuration} class (backend.md "Testing").
 */
class ObjectMapperTest {

  private final JavaClasses main =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("io.github.aborgatin.familyapp");

  @Test
  void onlyConfigurationMakesAnObjectMapper() {
    noClasses()
        .that()
        .areNotAnnotatedWith(Configuration.class)
        .should()
        .callConstructorWhere(
            DescribedPredicate.describe(
                "a new ObjectMapper",
                call -> call.getTargetOwner().isAssignableTo(ObjectMapper.class)))
        .orShould()
        .callMethod(JsonMapper.class, "builder")
        .because("JSON goes through the injected ObjectMapper bean, configured once (backend.md)")
        .check(main);
  }
}
