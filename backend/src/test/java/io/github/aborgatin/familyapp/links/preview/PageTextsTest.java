package io.github.aborgatin.familyapp.links.preview;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.aborgatin.familyapp.RuleCases;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The rules that make a Link's title and description of its page's title (spec #279, ticket #281).
 * {@link PageTexts#of} is the seam: the preview and the redo of saved Links both call it. In the
 * tables {@code ⏎} is a line break; every post and account is made up.
 */
class PageTextsTest {

  static Stream<Arguments> theTextsARowOnTheWebReliesOn() {
    return RuleCases.of("shared/cases/pageTexts.json", "cases");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void theTextsARowOnTheWebReliesOn(String name, JsonNode c) {
    assertThat(PageTexts.of(c.path("address").asText(), c.path("pageTitle").asText()))
        .isEqualTo(new PageTexts(c.path("title").asText(), c.path("description").asText()));
  }

  private static final String PAGE = "https://example.com/page";
  private static final String PHOTO = "https://www.instagram.com/p/abc/";
  private static final String REEL = "https://www.instagram.com/reel/abc/?igsh=1";

  private static PageTexts post(String text) {
    return PageTexts.of(
        PHOTO, "Кухня Пример в Instagram : \"%s\"".formatted(text.replace('⏎', '\n')));
  }

  private static String lines(String text) {
    return text == null ? null : text.replace('⏎', '\n');
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          Короткое название | Короткое название |
          Ровно шестьдесят знаков в этом названии, считая и пробелы те | Ровно шестьдесят знаков в этом названии, считая и пробелы те |
          Ровно шестьдесят один знак в этом названии, считая и пробелы! | Ровно шестьдесят один знак в этом названии, считая и… | Ровно шестьдесят один знак в этом названии, считая и пробелы!
          Слово которое кончается ровно там где стоит многоточие после пятидесяти | Слово которое кончается ровно там где стоит многоточие… | Слово которое кончается ровно там где стоит многоточие после пятидесяти
          Большая прогулка по старому городу за один выходной, день первый | Большая прогулка по старому городу за один выходной, день… | Большая прогулка по старому городу за один выходной, день первый
          Большая прогулка по старому городу за один выходной день, первый | Большая прогулка по старому городу за один выходной день… | Большая прогулка по старому городу за один выходной день, первый
          Две⏎строки   и пробелы | Две строки и пробелы |
          Пример #тег в Instagram : "текст" | Пример #тег в Instagram : "текст" |
          """)
  void anyPageGivesAShortTitleAndTheWholeOneWhenItWasCut(
      String pageTitle, String title, String description) {
    PageTexts texts = PageTexts.of(PAGE, lines(pageTitle));

    assertThat(texts).isEqualTo(new PageTexts(title, description));
  }

  @Test
  void aSingleLongWordIsCutInside() {
    assertThat(PageTexts.of(PAGE, "я".repeat(61)))
        .isEqualTo(new PageTexts("я".repeat(59) + "…", "я".repeat(61)));
    assertThat(PageTexts.of(PAGE, "я".repeat(60))).isEqualTo(new PageTexts("я".repeat(60), null));
  }

  @ParameterizedTest
  @ValueSource(strings = {"🎬", "👩‍👩‍👧", "👍🏽", "❤️", "🇷🇸"})
  void anEmojiIsNeverCutInHalf(String emoji) {
    int length = emoji.codePointCount(0, emoji.length());
    for (int before = 59 - length; before <= 59; before++) {
      String start = "я".repeat(before);
      String fits = before + length <= 59 ? start + emoji : start;
      assertThat(PageTexts.of(PAGE, start + emoji + "яя").title()).isEqualTo(fits + "…");
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {" ", "\n\n", "\u0001\u202E"})
  void aBlankPageTitleGivesNothing(String pageTitle) {
    assertThat(PageTexts.of(PAGE, pageTitle)).isEqualTo(new PageTexts(null, null));
    assertThat(PageTexts.of(PHOTO, pageTitle)).isEqualTo(new PageTexts(null, null));
    assertThat(PageTexts.of(PAGE, null)).isEqualTo(new PageTexts(null, null));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '`',
      textBlock =
          """
          Сырники за 15 минут | Сырники за 15 минут | Автор: Кухня Пример
          Сырники за 15 минут⏎Творог, яйцо, мука | Сырники за 15 минут… | Кухня Пример: Сырники за 15 минут⏎Творог, яйцо, мука
          Сырники готовы.⏎⏎Творог, яйцо | Сырники готовы… | Кухня Пример: Сырники готовы.⏎⏎Творог, яйцо
          Сырники, которые получаются с первого раза даже у тех, кто не готовит | Сырники, которые получаются с первого раза даже у тех, кто… | Кухня Пример: Сырники, которые получаются с первого раза даже у тех, кто не готовит
          Ровно шестьдесят знаков в этом названии, считая и пробелы те⏎Ещё | Ровно шестьдесят знаков в этом названии, считая и пробелы… | Кухня Пример: Ровно шестьдесят знаков в этом названии, считая и пробелы те⏎Ещё
          ⏎⏎  Сырники  ⏎ | Сырники | Автор: Кухня Пример
          Пирог "Мечта" и чай | Пирог "Мечта" и чай | Автор: Кухня Пример
          Пирог "Мечта" | Пирог "Мечта" | Автор: Кухня Пример
          "Мечта"⏎"Сон" | "Мечта"… | Кухня Пример: "Мечта"⏎"Сон"
          🔥🔥🔥⏎Сырники за 15 минут | Сырники за 15 минут | Кухня Пример: 🔥🔥🔥⏎Сырники за 15 минут
          !!!⏎Сырники⏎Творог | Сырники… | Кухня Пример: !!!⏎Сырники⏎Творог
          ❤️ | ❤️ | Автор: Кухня Пример
          Сказала: в Instagram : "привет" | Сказала: в Instagram : "привет" | Автор: Кухня Пример
          """)
  void aPostsTitleIsItsFirstLineAndTheDescriptionTheWholeTextWithItsAccount(
      String text, String title, String description) {
    assertThat(post(text)).isEqualTo(new PageTexts(title, lines(description)));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '`',
      textBlock =
          """
          Люблю #кофе по утрам | Люблю кофе по утрам | Автор: Кухня Пример
          Люблю #кофе. | Люблю кофе. | Автор: Кухня Пример
          Берём #кофе#молоко и лёд | Берём кофе молоко и лёд | Автор: Кухня Пример
          Рецепт дня #кофе #утро_дома | Рецепт дня | Автор: Кухня Пример
          Рецепт дня #кофе, #утро⏎#дом #чай | Рецепт дня | Автор: Кухня Пример
          Рецепт дня⏎.⏎.⏎#кофе #утро☕ | Рецепт дня | Автор: Кухня Пример
          #кофе #утро⏎Рецепт дня | Рецепт дня | Автор: Кухня Пример
          Рецепт дня⏎#кофе #утро⏎Вода и #зёрна тут | Рецепт дня… | Кухня Пример: Рецепт дня⏎Вода и зёрна тут
          Спасибо @primer за идею #кофе | Спасибо @primer за идею | Автор: Кухня Пример
          #кофе @primer | кофе @primer | Автор: Кухня Пример
          Мы #1 в городе | Мы #1 в городе | Автор: Кухня Пример
          Мы снова #1 | Мы снова #1 | Автор: Кухня Пример
          ✨ #кофе #утро ✨⏎Рецепт дня | Рецепт дня | Автор: Кухня Пример
          Рецепт дня #кофе #утро 🤍 ❤️ | Рецепт дня | Автор: Кухня Пример
          Рецепт дня: #кофе #утро | Рецепт дня | Автор: Кухня Пример
          Рецепт дня — #кофе | Рецепт дня | Автор: Кухня Пример
          Рецепт дня ##кофе ##утро | Рецепт дня | Автор: Кухня Пример
          Рецепт дня #кофе # | Рецепт дня | Автор: Кухня Пример
          Рецепт дня # | Рецепт дня | Автор: Кухня Пример
          Любим ##кофе по утрам | Любим кофе по утрам | Автор: Кухня Пример
          Нажми #️⃣ и звони | Нажми #️⃣ и звони | Автор: Кухня Пример
          Меню на example.com/page#menu тут | Меню на example.com/page#menu тут | Автор: Кухня Пример
          Пишем на C# и пьём чай | Пишем на C# и пьём чай | Автор: Кухня Пример
          """)
  void hashtagsGoWholeAtTheEndAndOnlyTheSignInsideASentence(
      String text, String title, String description) {
    assertThat(post(text)).isEqualTo(new PageTexts(title, lines(description)));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          https://www.instagram.com/p/abc/ | Публикация от Кухня Пример
          https://www.instagram.com/reel/abc/?igsh=1 | Видео от Кухня Пример
          https://instagram.com/tv/abc | Видео от Кухня Пример
          HTTPS://M.Instagram.com/primer/reel/abc/ | Видео от Кухня Пример
          https://www.instagram.com/p/abc/?from=/reel/ | Публикация от Кухня Пример
          """)
  void aPostWithoutWordsIsNamedAfterItsAccount(String address, String title) {
    for (String text : new String[] {": \"\"", ": \"#кофе #утро\"", " : \"#кофе\n.\n#утро\"", ""}) {
      assertThat(PageTexts.of(address, "Кухня Пример в Instagram" + text))
          .as(text)
          .isEqualTo(new PageTexts(title, null));
    }
  }

  @Test
  void theEnglishWordingIsUnderstoodToo() {
    assertThat(PageTexts.of(REEL, "Example Kitchen on Instagram: \"Pie\nFlour, eggs #pie\""))
        .isEqualTo(new PageTexts("Pie…", "Example Kitchen: Pie\nFlour, eggs"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"“Пирог”", "«Пирог»", "\"Пирог\""})
  void theQuotesAroundTheTextMayBeOfAnyKind(String quoted) {
    assertThat(PageTexts.of(PHOTO, "Кухня Пример в Instagram: " + quoted))
        .isEqualTo(new PageTexts("Пирог", "Автор: Кухня Пример"));
  }

  @Test
  void anAccountsNameMayHaveADot() {
    assertThat(PageTexts.of(PHOTO, "Пример • Кухня в Instagram : \"Пирог\""))
        .isEqualTo(new PageTexts("Пирог", "Автор: Пример • Кухня"));
  }

  @Test
  void invisibleCharactersAreLeftOutOfTheTitleAndTheHashtags() {
    assertThat(post("\u2800\u2800Рецепт\u2009дня\u200B #кофе\u200B #утро\u2060"))
        .isEqualTo(new PageTexts("Рецепт дня", "Автор: Кухня Пример"));
  }

  /** As {@code link.page_title} kept it before #281: one line, cut at 300, no closing quote. */
  @Test
  void aStoredPageTitleOnOneLineIsUnderstoodToo() {
    String text = "Пирог с яблоками и корицей для большой компании на выходных, а ещё #пирог #ябло";
    assertThat(PageTexts.of(PHOTO, "Кухня Пример в Instagram : \"" + text))
        .isEqualTo(
            new PageTexts(
                "Пирог с яблоками и корицей для большой компании на выходных…",
                "Кухня Пример: Пирог с яблоками и корицей для большой компании на выходных, а ещё"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Кухня Пример (@primer) • Фото и видео в Instagram",
        "Кухня Пример",
        "Новое в Instagram: обзор"
      })
  void anInstagramTitleOutsideThePatternIsAnyOtherPages(String pageTitle) {
    assertThat(PageTexts.of(PHOTO, pageTitle)).isEqualTo(new PageTexts(pageTitle, null));
  }

  @Test
  void aDescriptionHasAtMost4000Characters() {
    PageTexts post = post("Первая строка⏎" + "слово ".repeat(3000));
    assertThat(post.title()).isEqualTo("Первая строка…");
    assertThat(post.description()).startsWith("Кухня Пример: Первая строка\nслово ").endsWith("…");
    assertThat(post.description().length()).isBetween(3990, 4000);

    PageTexts page = PageTexts.of(PAGE, "слово ".repeat(200_000));
    assertThat(page.description().length()).isBetween(3990, 4000);
  }

  @Test
  void aTextOfThousandsOfHashtagsIsReadToo() {
    assertThat(post("Пирог " + "#а ".repeat(5000)).title()).isEqualTo("Пирог");
    assertThat(post("Пирог " + "#а".repeat(5000)).title()).isEqualTo("Пирог");
    assertThat(post("#а ".repeat(5000)).title()).isEqualTo("Публикация от Кухня Пример");
    assertThat(post("Пирог " + "#а ".repeat(3000) + "и чай").title()).startsWith("Пирог а а а");
  }
}
