package io.github.aborgatin.familyapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The API returns codes, never human text (CODING_STANDARDS I1): Russian in {@code src/main} fails
 * outside the files allowed to hold Russian copy, {@link #ALLOWED}. In Java only string literals
 * count (a comment may quote a screen's name, «Цели и сферы»); in any other file every Cyrillic
 * letter does.
 */
class RussianCopyTest {

  private static final Path MAIN = Path.of("src/main");

  /** A file, or a folder ending in {@code /}, under src/main, with why it may hold Russian. */
  private static final Map<String, String> ALLOWED =
      Map.ofEntries(
          Map.entry(
              "java/io/github/aborgatin/familyapp/goals/LifeAreaService.java",
              "seed data: the default Life areas a Member starts with"),
          Map.entry(
              "java/io/github/aborgatin/familyapp/links/StartingFolders.java",
              "seed data: the name of the Folder a Member starts with"),
          Map.entry(
              "java/io/github/aborgatin/familyapp/links/page/ArticleText.java",
              "words of other sites' pages that are no text of an article: only looked for (#319)"),
          Map.entry(
              "java/io/github/aborgatin/familyapp/links/preview/PageTexts.java",
              "a post's title and description, stored like the page's own words (I1)"),
          Map.entry(
              "java/io/github/aborgatin/familyapp/links/SavedLink.java",
              "the name of a video without a title, where a push or an Assistant names the Link (I1)"),
          Map.entry(
              "java/io/github/aborgatin/familyapp/links/shortcut/ShortcutMessages.java",
              "the iOS Shortcut shows the server's texts as they are (I1)"),
          Map.entry(
              "java/io/github/aborgatin/familyapp/lists/list/ShoppingListDefaults.java",
              "seed data: the Default Shopping lists and their Categories"),
          Map.entry(
              "java/io/github/aborgatin/familyapp/mcp/server/",
              "the MCP server speaks to an Assistant: tool error messages, summaries, the Unnamed"
                  + " category's name and tool descriptions naming the app's screens (I1)"),
          Map.entry(
              "resources/application.yml",
              "the MCP server's instructions, naming the app's screens (I1)"),
          Map.entry(
              "resources/announcements.json",
              "an Announcement's hand-written title and body, shown as written (I1)"),
          Map.entry(
              "java/io/github/aborgatin/familyapp/notifications/announcement/Announcements.java",
              "the Update summary's title and body, sent like an Announcement's own text (I1)"),
          Map.entry(
              "resources/db/migration/", "seed data and comments of append-only migrations (S5)"));

  private static final Pattern CYRILLIC = Pattern.compile("\\p{IsCyrillic}");

  @Test
  void russianOnlyInTheFilesAllowedToHoldIt() throws IOException {
    assertThat(found(MAIN))
        .as(
            "Russian in src/main outside RussianCopyTest.ALLOWED (CODING_STANDARDS I1): send a"
                + " code and params and let the web app say it, or allow the file with a reason")
        .isEmpty();
  }

  @Test
  void javaCommentsMayQuoteRussianButStringsMayNot(@TempDir Path tree) throws IOException {
    Path java = tree.resolve("java/app/Copy.java");
    Files.createDirectories(java.getParent());
    Files.writeString(
        java,
        """
        /** The «Покупки» screen's lists. */
        class Copy {
          // «Без категории» is the web's
          char c = '"';
          String code = "list.not_found"; /* «Списки» */
        }
        """);
    assertThat(found(tree)).isEmpty();

    Files.writeString(java, "class Copy {\n  String text = \"Список не найден\";\n}\n");
    assertThat(found(tree)).containsExactly("java/app/Copy.java:2: \"Список не найден\"");

    Files.writeString(java, "class Copy {\n  String text = \"\"\"\n    Список\n    \"\"\";\n}\n");
    assertThat(found(tree)).hasSize(1);

    Path yml = tree.resolve("resources/other.yml");
    Files.createDirectories(yml.getParent());
    Files.writeString(yml, "title: Семья\n");
    assertThat(found(tree)).hasSize(2);
  }

  /** {@code path:line: text} of each Russian string or line not allowed. */
  private static List<String> found(Path root) throws IOException {
    List<String> found = new ArrayList<>();
    try (Stream<Path> files = Files.walk(root)) {
      files
          .filter(Files::isRegularFile)
          .forEach(
              file -> {
                String name = root.relativize(file).toString().replace('\\', '/');
                if (ALLOWED.keySet().stream()
                    .anyMatch(
                        allowed ->
                            allowed.endsWith("/")
                                ? name.startsWith(allowed)
                                : name.equals(allowed))) {
                  return;
                }
                String text = read(file);
                List<int[]> spans =
                    name.endsWith(".java")
                        ? stringLiterals(text)
                        : List.of(new int[] {0, text.length()});
                for (int[] span : spans) {
                  String part = text.substring(span[0], span[1]);
                  if (CYRILLIC.matcher(part).find()) {
                    int line =
                        (int) text.substring(0, span[0]).chars().filter(c -> c == '\n').count() + 1;
                    found.add(
                        name + ":" + line + ": " + (name.endsWith(".java") ? part : "Cyrillic"));
                  }
                }
              });
    }
    return found;
  }

  private static String read(Path file) {
    try {
      return Files.readString(file);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The start and end of each string literal and text block, skipping comments and chars. */
  static List<int[]> stringLiterals(String java) {
    List<int[]> spans = new ArrayList<>();
    int i = 0;
    int n = java.length();
    while (i < n) {
      if (java.startsWith("//", i)) {
        int end = java.indexOf('\n', i);
        i = end < 0 ? n : end + 1;
      } else if (java.startsWith("/*", i)) {
        int end = java.indexOf("*/", i + 2);
        i = end < 0 ? n : end + 2;
      } else if (java.startsWith("\"\"\"", i)) {
        int end = java.indexOf("\"\"\"", i + 3);
        while (end > 0 && java.charAt(end - 1) == '\\') {
          end = java.indexOf("\"\"\"", end + 1);
        }
        end = end < 0 ? n : end + 3;
        spans.add(new int[] {i, end});
        i = end;
      } else if (java.charAt(i) == '"' || java.charAt(i) == '\'') {
        char quote = java.charAt(i);
        int j = i + 1;
        while (j < n && java.charAt(j) != quote && java.charAt(j) != '\n') {
          j += java.charAt(j) == '\\' ? 2 : 1;
        }
        if (quote == '"') {
          spans.add(new int[] {i, Math.min(j + 1, n)});
        }
        i = j + 1;
      } else {
        i++;
      }
    }
    return spans;
  }
}
