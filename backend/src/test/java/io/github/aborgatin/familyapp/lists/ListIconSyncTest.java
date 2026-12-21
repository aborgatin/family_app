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
 * A List icon through the sync push and pull (spec #13, ticket #212): a List's {@code icon} and
 * {@code iconColor}, codes from fixed sets, optional fields of the List upsert; none means the List
 * kind's icon. Two {@code Browser}s play Anna's phone and Boris's phone; every test starts with
 * Anna's Shared Shopping list «Подарки».
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class ListIconSyncTest {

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
  void aPushChoosesTheIconAndTheOtherMembersPullReturnsIt() throws Exception {
    pushApplied(anna, icon(gifts, "gift", "purple"));

    assertThat(SyncRequests.fields(boris, "list", gifts))
        .containsEntry("icon", "gift")
        .containsEntry("iconColor", "purple");
  }

  @Test
  void aNewListHasNoIconOfItsOwn() throws Exception {
    assertThat(SyncRequests.fields(boris, "list", gifts))
        .containsEntry("icon", null)
        .containsEntry("iconColor", null);
  }

  @Test
  void aListIsCreatedWithItsIcon() throws Exception {
    UUID trip = UUID.randomUUID();
    pushApplied(
        anna,
        SyncRequests.upsert(
            "list",
            trip,
            """
            {"name":"Поездка","kind":"TODO","visibility":"SHARED","icon":"plane","iconColor":"teal"}
            """));

    assertThat(SyncRequests.fields(boris, "list", trip))
        .containsEntry("icon", "plane")
        .containsEntry("iconColor", "teal");
  }

  @Test
  void anUpsertWithoutTheFieldsKeepsTheIcon() throws Exception {
    pushApplied(anna, icon(gifts, "gift", "purple"));

    pushApplied(anna, SyncRequests.upsert("list", gifts, "{\"name\":\"Подарки на НГ\"}"));

    assertThat(SyncRequests.fields(boris, "list", gifts))
        .containsEntry("name", "Подарки на НГ")
        .containsEntry("icon", "gift")
        .containsEntry("iconColor", "purple");
  }

  @Test
  void nullGoesBackToTheKindsIcon() throws Exception {
    pushApplied(anna, icon(gifts, "gift", "purple"));

    pushApplied(anna, SyncRequests.upsert("list", gifts, "{\"icon\":null,\"iconColor\":null}"));

    assertThat(SyncRequests.fields(boris, "list", gifts))
        .containsEntry("icon", null)
        .containsEntry("iconColor", null);
  }

  @Test
  void eitherMemberOfASharedListChangesItsIcon() throws Exception {
    pushApplied(boris, icon(gifts, "star", "orange"));

    assertThat(SyncRequests.fields(anna, "list", gifts))
        .containsEntry("icon", "star")
        .containsEntry("iconColor", "orange");
  }

  @Test
  void onlyTheOwnerChangesAPrivateListsIcon() throws Exception {
    UUID mine = UUID.randomUUID();
    pushApplied(anna, list(mine, "Мои дела", "TODO", "PRIVATE"), icon(mine, "book", "blue"));

    SyncRequests.push(boris, icon(mine, "star", "orange"))
        .andExpect(jsonPath("$.results[0].status").value("rejected"))
        .andExpect(jsonPath("$.results[0].code").value("list.not_found"));

    assertThat(SyncRequests.fields(anna, "list", mine))
        .containsEntry("icon", "book")
        .containsEntry("iconColor", "blue");
  }

  @Test
  void anUnknownPictureOrColourIsRejectedWithItsField() throws Exception {
    pushApplied(anna, icon(gifts, "gift", "purple"));

    SyncRequests.push(
            anna,
            icon(gifts, "unicorn", "purple"),
            icon(gifts, "gift", "gold"),
            SyncRequests.upsert("list", gifts, "{\"icon\":7}"))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected", "rejected")))
        .andExpect(jsonPath("$.results[0].code").value("list.icon_invalid"))
        .andExpect(jsonPath("$.results[0].params.field").value("icon"))
        .andExpect(jsonPath("$.results[1].code").value("list.icon_color_invalid"))
        .andExpect(jsonPath("$.results[1].params.field").value("iconColor"))
        .andExpect(jsonPath("$.results[2].code").value("validation.failed"));

    assertThat(SyncRequests.fields(boris, "list", gifts))
        .containsEntry("icon", "gift")
        .containsEntry("iconColor", "purple");
  }

  private static String icon(UUID listId, String icon, String color) {
    return SyncRequests.upsert(
        "list", listId, "{\"icon\":\"%s\",\"iconColor\":\"%s\"}".formatted(icon, color));
  }
}
