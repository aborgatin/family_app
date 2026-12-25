package io.github.aborgatin.familyapp;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaMember;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Backend names use the GLOSSARY.md terms (CODING_STANDARDS N1): a class, field or method whose
 * name has an avoid-word as one of its words ({@code UserService}, {@code completedAt}, {@code
 * TASK_LIMIT}) fails. The words are the web's: this reads {@code GLOSSARY_AVOID} from {@code
 * web/eslint.config.js} (the {@code n1/glossary-names} rule) and matches them the same way, so the
 * two lists never drift. Methods a library type declares (an override of Spring's {@code
 * loadUserByUsername}) are not the app's names and are skipped. An entry with {@code termIn} (an
 * Idea's and a Kept page's author, a Link's and a Recipe's note; GLOSSARY "Idea", "Link", "Recipe")
 * is the term inside those modules, as it is in the web's folders of those features.
 */
class GlossaryNamesTest {

  /**
   * Names kept with an avoid-word, each with the reason: the full name, as the failure prints it.
   */
  private static final Map<String, String> ALLOWED =
      Map.of(
          "io.github.aborgatin.familyapp.family.PasswordResetCompleted",
          "the event of a Password reset that went through, not an Item's state",
          "io.github.aborgatin.familyapp.goals.ProgressKind.BY_TASKS",
          "a stored and synced value (goal.progress_kind, V28__goal.sql): renaming it is a migration",
          "io.github.aborgatin.familyapp.medical.IllnessEvent$Kind.NOTE",
          "the stored kind of a Note event (GLOSSARY), as the web's NoteEvent",
          "io.github.aborgatin.familyapp.mcp.server.MedicalRecordKind.NOTE",
          "the kind code of a Note event (GLOSSARY) an Assistant reads and writes",
          "io.github.aborgatin.familyapp.mcp.server.ToolErrors.IDEA_QUESTION_FROM_AUTHOR",
          "the ideas module's error code idea.question_from_author, an Idea's author (GLOSSARY Idea)");

  private static final Path ESLINT_CONFIG = Path.of("../web/eslint.config.js");

  private final JavaClasses main =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("io.github.aborgatin.familyapp");

  /** One {@code GLOSSARY_AVOID} entry. */
  record AvoidWord(String word, String use, Pattern name, List<String> termIn) {}

  private static final String APP = "io.github.aborgatin.familyapp.";

  @Test
  void backendNamesUseTheGlossaryTerms() throws IOException {
    List<AvoidWord> words = avoidWords();
    assertThat(words).as("GLOSSARY_AVOID in %s", ESLINT_CONFIG).hasSizeGreaterThan(10);

    TreeSet<String> found = new TreeSet<>();
    for (JavaClass type : main) {
      if (type.getSimpleName().isEmpty()) {
        continue; // an anonymous class: its members are checked, its name is the compiler's
      }
      List<AvoidWord> here =
          words.stream()
              .filter(
                  avoid ->
                      avoid.termIn().stream()
                          .noneMatch(m -> (type.getPackageName() + ".").startsWith(APP + m + ".")))
              .toList();
      check(here, type.getSimpleName(), type.getName(), found);
      Stream.<JavaMember>concat(type.getFields().stream(), type.getMethods().stream())
          .filter(member -> !member.getModifiers().contains(JavaModifier.SYNTHETIC))
          .filter(member -> !(member instanceof JavaMethod method && declaredByLibrary(method)))
          .forEach(
              member ->
                  check(here, member.getName(), type.getName() + "." + member.getName(), found));
    }
    assertThat(found)
        .as("names with a GLOSSARY.md avoid-word (CODING_STANDARDS N1); rename to the term")
        .isEmpty();
  }

  private static void check(List<AvoidWord> words, String name, String where, Set<String> found) {
    if (name.contains("$") || ALLOWED.containsKey(where)) {
      return; // a lambda's or a record's generated name
    }
    for (AvoidWord avoid : words) {
      if (avoid.name().matcher(name).find()) {
        found.add(where + ": \"" + avoid.word() + "\", use " + avoid.use());
      }
    }
  }

  /** A method that overrides or implements one a type outside the app declares. */
  private static boolean declaredByLibrary(JavaCodeUnit method) {
    JavaClass owner = method.getOwner();
    return Stream.concat(
            owner.getAllRawSuperclasses().stream(), owner.getAllRawInterfaces().stream())
        .filter(type -> !type.getPackageName().startsWith("io.github.aborgatin.familyapp"))
        .anyMatch(
            type ->
                type.getMethods().stream()
                    .anyMatch(
                        other ->
                            other.getName().equals(method.getName())
                                && other
                                    .getRawParameterTypes()
                                    .equals(method.getRawParameterTypes())));
  }

  private static final Pattern ENTRY = Pattern.compile("\\{\\s*word:\\s*'(\\w+)'[^}]*}");

  /** The entries of {@code GLOSSARY_AVOID}, each with the ESLint rule's identifier pattern. */
  static List<AvoidWord> avoidWords() throws IOException {
    String config = Files.readString(ESLINT_CONFIG);
    int start = config.indexOf("const GLOSSARY_AVOID = [");
    assertThat(start).as("GLOSSARY_AVOID in %s", ESLINT_CONFIG).isNotNegative();
    String list = config.substring(start, config.indexOf("];", start));
    List<AvoidWord> words = new ArrayList<>();
    Matcher entry = ENTRY.matcher(list);
    while (entry.find()) {
      String text = entry.group();
      words.add(
          new AvoidWord(
              entry.group(1),
              key(text, "use").orElseThrow(),
              Pattern.compile(
                  identifierWord(
                      entry.group(1), key(text, "unlessAfter"), key(text, "unlessBefore"))),
              modules(text)));
    }
    return words;
  }

  private static Optional<String> key(String entry, String key) {
    Matcher value = Pattern.compile(key + ":\\s*'([^']*)'").matcher(entry);
    return value.find() ? Optional.of(value.group(1)) : Optional.empty();
  }

  /** The entry's {@code termIn}: a list of modules, empty when it has none. */
  private static List<String> modules(String entry) {
    Matcher list = Pattern.compile("termIn:\\s*\\[([^\\]]*)]").matcher(entry);
    return list.find()
        ? Pattern.compile("'([^']*)'")
            .matcher(list.group(1))
            .results()
            .map(m -> m.group(1))
            .toList()
        : List.of();
  }

  /** {@code identifierWord} of web/eslint.config.js, in Java: the word as one word of a name. */
  static String identifierWord(
      String word, Optional<String> unlessAfter, Optional<String> unlessBefore) {
    String lower = unlessAfter.map(after -> "(?<!" + after + ")").orElse("");
    String upper =
        unlessAfter.map(after -> "(?<!" + after.toUpperCase(Locale.ROOT) + "_)").orElse("");
    String next = unlessBefore.map(before -> "(?!" + before + ")").orElse("");
    String upperNext =
        unlessBefore.map(before -> "(?!_" + before.toUpperCase(Locale.ROOT) + ")").orElse("");
    String cap = Character.toUpperCase(word.charAt(0)) + word.substring(1);
    String end = "(?:e?s)?" + next + "(?=[A-Z0-9_]|$)";
    return String.join(
        "|",
        "(?:^|_)" + word + end,
        "(?:^|(?<=[a-z0-9_]))" + lower + cap + end,
        "(?:^|_)" + upper + word.toUpperCase(Locale.ROOT) + "(?:E?S)?" + upperNext + "(?=_|$)");
  }

  @Test
  void theWebsPatternFindsTheWordAsAWordOfAName() {
    Pattern user = Pattern.compile(identifierWord("user", Optional.empty(), Optional.empty()));
    assertThat(Stream.of("user", "userId", "currentUser", "UserService", "USERS", "MAX_USER"))
        .allMatch(name -> user.matcher(name).find());
    assertThat(Stream.of("username2x", "superuser", "Usery", "member"))
        .noneMatch(name -> user.matcher(name).find());
    Pattern note = Pattern.compile(identifierWord("note", Optional.empty(), Optional.of("Event")));
    assertThat(note.matcher("NoteEvent").find()).isFalse();
    assertThat(note.matcher("itemNote").find()).isTrue();
  }
}
