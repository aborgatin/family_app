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

  @Test
  void anArticleKeptBeforeStaysToReadSearchAndDelete() throws Exception {
    save(ADDRESS);
    KeptPageRows.insertArticle(jdbc, film, "Вера Колесова", List.of("Берите с запасом седла."));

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
  void anArticleStillToBeReadWhenTheTrialEndedHasFailedAtOnce() throws Exception {
    internet.page(ADDRESS, ArticlePage.with("").html());
    save(ADDRESS);
    KeptPageRows.queue(jdbc, film, ADDRESS, PageState.SAVING);

    pagesRead();

    assertThat(state()).isEqualTo("FAILED");
    assertThat(kept(boris, film)).isNull();
  }
}
