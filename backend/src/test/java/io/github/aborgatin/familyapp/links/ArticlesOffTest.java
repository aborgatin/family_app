package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static io.github.aborgatin.familyapp.links.ArticlePage.ADDRESS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.SyncRequests;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.json.JsonCompareMode;

/** Without the trial of articles, as the app is by default (spec #305, ticket #319). */
class ArticlesOffTest extends PreviewTest {

  @Autowired Links links;

  @Test
  void theDevicesLearnThatThereIsNone() throws Exception {
    boris
        .get("/api/links/kept-pages")
        .andExpect(status().isOk())
        .andExpect(content().json("{\"articles\":false}", JsonCompareMode.STRICT));
  }

  @Test
  void anArticleIsRefused() throws Exception {
    internet.page(ADDRESS, ArticlePage.with("").html());
    save(ADDRESS);

    ask(boris, film, 409);

    pagesRead();
    assertThat(state()).isNull();
    assertThat(kept(boris, film)).isNull();
  }

  /** As the trial left it. */
  private void keptArticle() {
    KeptPageRows.insert(jdbc, film, "Вера Колесова", List.of("Берите с запасом седла."));
    jdbc.update("UPDATE link SET kept_posts = 0 WHERE id = ?", film);
    jdbc.update(
        "UPDATE kept_page SET parts = replace(parts::text, 'POST', 'PARAGRAPH')::jsonb"
            + " WHERE link_id = ?",
        film);
  }

  @Test
  void anArticleKeptBeforeStaysToReadSearchAndDelete() throws Exception {
    save(ADDRESS);
    keptArticle();

    assertThat(kept(boris, film)).extracting("parts").asString().contains("Берите с запасом");
    assertThat(links.search(UUID.fromString(SyncRequests.memberId(boris)), "запасом"))
        .extracting(SavedLink::id)
        .containsExactly(film);
    ask(boris, film, 409); // Nor is it got again.
    pushApplied(boris, SyncRequests.delete("kept_page", keptPageId(boris, film)));

    assertThat(kept(boris, film)).isNull();
    assertThat(field(film, "keptPosts")).isNull();
  }

  @Test
  void anArticleStillToBeReadWhenTheTrialEndedHasFailed() throws Exception {
    internet.page(ADDRESS, ArticlePage.with("").html());
    save(ADDRESS);
    jdbc.update("UPDATE link SET page_state = 'SAVING' WHERE id = ?", film);
    jdbc.update(
        "INSERT INTO pending_kept_page (link_id, address, due_at) VALUES (?, ?, now() - interval '1 year')",
        film,
        ADDRESS);

    everyTry("SAVING", "FAILED");

    assertThat(kept(boris, film)).isNull();
  }
}
