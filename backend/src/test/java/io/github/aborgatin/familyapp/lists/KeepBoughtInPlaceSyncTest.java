package io.github.aborgatin.familyapp.lists;

import static io.github.aborgatin.familyapp.ListOperations.list;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Keep bought in place through the sync push and pull (spec #145, ticket #147): a Shopping list's
 * {@code keepBoughtInPlace}, the same for both Members, a partial field of the List upsert. Two
 * {@code Browser}s play Anna's phone and Boris's phone; every test starts with Anna's Shared
 * Shopping list «Подарки».
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class KeepBoughtInPlaceSyncTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  Browser boris;
  final UUID gifts = UUID.randomUUID();

  @BeforeEach
  void annaAndBorisShareAShoppingList() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    pushApplied(anna, list(gifts, "Подарки", "SHOPPING", "SHARED"));
  }

  @Test
  void aNewListDoesNotKeepBoughtInPlace() throws Exception {
    assertThat(SyncRequests.fields(boris, "list", gifts)).containsEntry("keepBoughtInPlace", false);
  }

  @Test
  void aPushTurnsItOnAndTheOtherMembersPullReturnsIt() throws Exception {
    pushApplied(anna, keepBoughtInPlace(gifts, true));

    assertThat(SyncRequests.fields(boris, "list", gifts)).containsEntry("keepBoughtInPlace", true);

    pushApplied(anna, keepBoughtInPlace(gifts, false));

    assertThat(SyncRequests.fields(boris, "list", gifts)).containsEntry("keepBoughtInPlace", false);
  }

  @Test
  void anUpsertWithoutTheFieldKeepsIt() throws Exception {
    pushApplied(anna, keepBoughtInPlace(gifts, true));

    pushApplied(anna, SyncRequests.upsert("list", gifts, "{\"name\":\"Подарки на НГ\"}"));

    assertThat(SyncRequests.fields(boris, "list", gifts))
        .containsEntry("name", "Подарки на НГ")
        .containsEntry("keepBoughtInPlace", true);
  }

  @Test
  void aMemberWhoIsNotTheOwnerChangesIt() throws Exception {
    pushApplied(boris, keepBoughtInPlace(gifts, true));

    assertThat(SyncRequests.fields(anna, "list", gifts)).containsEntry("keepBoughtInPlace", true);
  }

  @Test
  void onlyAShoppingListKeepsBoughtInPlace() throws Exception {
    UUID chores = UUID.randomUUID();
    UUID wishes = UUID.randomUUID();
    pushApplied(
        anna,
        list(chores, "Дела по дому", "TODO", "SHARED"),
        list(wishes, "Желания Даши", "WISH", "SHARED"));

    SyncRequests.push(
            anna,
            keepBoughtInPlace(chores, true),
            keepBoughtInPlace(wishes, true),
            keepBoughtInPlace(chores, false))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected", "applied")))
        .andExpect(jsonPath("$.results[0].code").value("list.keep_bought_not_shopping"))
        .andExpect(jsonPath("$.results[0].params.listId").value(chores.toString()))
        .andExpect(jsonPath("$.results[1].code").value("list.keep_bought_not_shopping"));

    assertThat(SyncRequests.fields(boris, "list", chores))
        .containsEntry("keepBoughtInPlace", false);
    assertThat(SyncRequests.fields(boris, "list", wishes))
        .containsEntry("keepBoughtInPlace", false);
  }

  @Test
  void theFieldIsOnlyEverABoolean() throws Exception {
    SyncRequests.push(
            anna,
            SyncRequests.upsert("list", gifts, "{\"keepBoughtInPlace\":\"yes\"}"),
            SyncRequests.upsert("list", gifts, "{\"keepBoughtInPlace\":null}"))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected")))
        .andExpect(
            jsonPath("$.results[0].params.errors[?(@.field=='keepBoughtInPlace')].code")
                .value("value.invalid"))
        .andExpect(
            jsonPath("$.results[1].params.errors[?(@.field=='keepBoughtInPlace')].code")
                .value("value.invalid"));
  }

  static String keepBoughtInPlace(UUID listId, boolean keep) {
    return SyncRequests.upsert("list", listId, "{\"keepBoughtInPlace\":%s}".formatted(keep));
  }
}
