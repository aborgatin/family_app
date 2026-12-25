package io.github.aborgatin.familyapp.links;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * A made-up page of a site with articles (spec #305, ticket #319), of the shape real ones have: the
 * text in one place, around it what the app must not take for it.
 */
final class ArticlePage {

  static final String ADDRESS = "http://velo.example/kak-vybrat";
  static final String AUTHOR = "Вера Колесова";
  static final String TITLE = "Как выбрать детский велосипед";

  /** Two paragraphs, enough for an article by themselves. */
  static final String FIRST = sentence("Рост важнее возраста", 5);

  static final String SECOND = sentence("Лёгкая рама лучше многих скоростей", 5);

  private final String text;

  private ArticlePage(String text) {
    this.text = text;
  }

  /** An article of this markup after its title. */
  static ArticlePage of(String markup) {
    return new ArticlePage(markup);
  }

  /** An article long enough, with this markup between its two paragraphs. */
  static ArticlePage with(String markup) {
    return of("<p>" + FIRST + "</p>" + markup + "<p>" + SECOND + "</p>");
  }

  /** The words so many times, as sentences. */
  static String sentence(String words, int times) {
    return IntStream.rangeClosed(1, times)
        .mapToObj(n -> words + ", и это правило номер " + n + " в нашем списке.")
        .collect(Collectors.joining(" "));
  }

  String html() {
    return """
        <!doctype html><html><head><title>%1$s — Велоблог</title>
        <meta name="author" content="%2$s"><meta property="og:site_name" content="Велоблог">
        <meta property="og:title" content="%1$s">
        <style>.lead { color: red }</style><script>var text = "Скрипт в шапке";</script></head>
        <body>
        <header class="site-header"><a href="/">Велоблог</a><nav><ul><li><a href="/a">Обзоры</a></li>
        <li><a href="/b">Советы</a></li></ul></nav></header>
        <div class="page"><div class="main">
          <article>
            <h1>%1$s</h1>
            <div class="content">%3$s</div>
            <div class="share-buttons">Поделиться с друзьями в сети</div>
          </article>
          <div class="sidebar"><p>%4$s</p></div>
          <section id="comments"><h2>Комментарии</h2><div class="comment"><p>%5$s</p></div></section>
          <div class="related"><h3>Читайте также</h3><a href="/c">Как выбрать самокат для города</a></div>
        </div></div>
        <footer><p>Все права защищены, копировать нельзя без ссылки на велоблог и его авторов.</p></footer>
        <script>document.write("Скрипт внизу");</script>
        </body></html>
        """
        .formatted(
            TITLE,
            AUTHOR,
            text,
            sentence("Подпишитесь на нашу рассылку", 3),
            sentence("А мы взяли на вырост", 20));
  }
}
