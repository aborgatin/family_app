package io.github.aborgatin.familyapp.lists;

import static io.github.aborgatin.familyapp.ListOperations.add;
import static io.github.aborgatin.familyapp.ListOperations.done;
import static io.github.aborgatin.familyapp.ListOperations.list;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import java.util.List;
import java.util.Map;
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
 * The Category a name last had in a Shopping list (spec #218, ticket #255), which its Item history
 * remembers: where a Recipe's product lands. Seen through the pull, as the web app reads it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class ItemHistoryCategorySyncTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  Browser boris;
  final UUID groceries = UUID.randomUUID();
  final UUID market = UUID.randomUUID();
  final UUID dairy = UUID.randomUUID();
  final UUID food = UUID.randomUUID();

  @BeforeEach
  void aShoppingListWithTwoCategoriesAndAnother() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    SyncRequests.pushApplied(
        anna,
        list(groceries, "Супермаркет", "SHOPPING", "SHARED"),
        list(market, "Рынок", "SHOPPING", "SHARED"),
        category(dairy, groceries, "Молочное"),
        category(food, groceries, "Еда"));
  }

  @Test
  void aNameRemembersTheCategoryItWasAddedToInThatListOnly() throws Exception {
    SyncRequests.pushApplied(
        anna, addTo(UUID.randomUUID(), "Молоко", dairy), add(UUID.randomUUID(), market, "Молоко"));

    assertThat(remembered(boris, groceries, "Молоко")).isEqualTo(dairy.toString());
    assertThat(remembered(boris, market, "Молоко")).isNull();
  }

  @Test
  void movingAnItemByHandMovesItsNameWithoutUsingItAgain() throws Exception {
    UUID milk = UUID.randomUUID();
    SyncRequests.pushApplied(anna, addTo(milk, "Молоко", food));
    Object usedAt = row(anna, groceries, "Молоко").get("lastUsedAt");

    SyncRequests.pushApplied(boris, moveTo(milk, dairy));

    assertThat(row(anna, groceries, "Молоко"))
        .containsEntry("categoryId", dairy.toString())
        .containsEntry("lastUsedAt", usedAt);

    SyncRequests.pushApplied(boris, moveTo(milk, null));
    assertThat(remembered(anna, groceries, "Молоко")).isNull();
  }

  @Test
  void renamingOrReopeningAnItemRemembersItsCategoryUnderItsName() throws Exception {
    UUID milk = UUID.randomUUID();
    UUID kefir = UUID.randomUUID();
    SyncRequests.pushApplied(anna, addTo(milk, "Молоко", dairy), done(milk, true));
    SyncRequests.pushApplied(
        anna,
        addTo(kefir, "Малоко", food),
        SyncRequests.upsert("item", kefir, "{\"text\":\"Молоко\"}"));
    assertThat(remembered(boris, groceries, "Молоко")).isEqualTo(food.toString());

    SyncRequests.pushApplied(boris, done(milk, false));

    assertThat(remembered(anna, groceries, "Молоко")).isEqualTo(dairy.toString());
  }

  @Test
  void movingAnItemDoesNotBringBackANameRemovedFromTheHistory() throws Exception {
    UUID milk = UUID.randomUUID();
    SyncRequests.pushApplied(anna, addTo(milk, "Малоко", food));
    UUID row = ItemHistorySyncTest.historyId(anna, "Малоко");
    SyncRequests.pushApplied(anna, SyncRequests.delete("item_history", row));

    SyncRequests.pushApplied(anna, moveTo(milk, dairy));

    assertThat(SyncRequests.changes(anna, "item_history")).isEmpty();
  }

  @Test
  void deletingACategoryForgetsItForEveryName() throws Exception {
    UUID milk = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, addTo(milk, "Молоко", dairy), addTo(UUID.randomUUID(), "Хлеб", food));
    SyncRequests.pushApplied(anna, SyncRequests.delete("item", milk));

    SyncRequests.pushApplied(boris, SyncRequests.delete("category", dairy));

    assertThat(remembered(anna, groceries, "Молоко")).isNull();
    assertThat(remembered(anna, groceries, "Хлеб")).isEqualTo(food.toString());
  }

  @Test
  void namesThatDifferInYoAndCaseAreOneName() throws Exception {
    SyncRequests.pushApplied(anna, addTo(UUID.randomUUID(), "Свёкла", food));
    SyncRequests.pushApplied(boris, addTo(UUID.randomUUID(), " СВЕКЛА", dairy));

    assertThat(ItemHistorySyncTest.names(SyncRequests.changes(anna, "item_history")))
        .containsExactly("СВЕКЛА");
    assertThat(remembered(anna, groceries, "СВЕКЛА")).isEqualTo(dairy.toString());
  }

  @Test
  void thePrivateListsMemoryNeverReachesTheOtherMember() throws Exception {
    UUID secret = UUID.randomUUID();
    UUID gifts = UUID.randomUUID();
    long since = SyncRequests.version(SyncRequests.pull(anna, 0));

    SyncRequests.pushApplied(
        boris,
        list(secret, "Подарки Анне", "SHOPPING", "PRIVATE"),
        category(gifts, secret, "Украшения"),
        SyncRequests.upsert(
            "item",
            UUID.randomUUID(),
            "{\"listId\":\"%s\",\"text\":\"Серьги\",\"categoryId\":\"%s\"}"
                .formatted(secret, gifts)));

    assertThat(remembered(boris, secret, "Серьги")).isEqualTo(gifts.toString());
    for (long version : new long[] {0, since}) {
      assertThat(SyncRequests.pull(anna, version).andReturn().getResponse().getContentAsString())
          .doesNotContain("Серьги", "Украшения");
    }
  }

  private static String category(UUID id, UUID listId, String name) {
    return SyncRequests.upsert(
        "category",
        id,
        "{\"listId\":\"%s\",\"name\":\"%s\",\"position\":1}".formatted(listId, name));
  }

  /** Adds an Item to this Category of Супермаркет. */
  private String addTo(UUID id, String text, UUID categoryId) {
    return SyncRequests.upsert(
        "item",
        id,
        "{\"listId\":\"%s\",\"text\":\"%s\",\"categoryId\":\"%s\"}"
            .formatted(groceries, text, categoryId));
  }

  private static String moveTo(UUID id, UUID categoryId) {
    String category = categoryId == null ? "null" : "\"" + categoryId + "\"";
    return SyncRequests.upsert("item", id, "{\"categoryId\":" + category + "}");
  }

  /** The Category the List remembers for the name, as this Member pulls it. */
  private static Object remembered(Browser device, UUID listId, String name) throws Exception {
    Map<String, Object> row = row(device, listId, name);
    assertThat(row).containsKey("categoryId");
    return row.get("categoryId");
  }

  private static Map<String, Object> row(Browser device, UUID listId, String name)
      throws Exception {
    List<Map<String, Object>> rows =
        SyncRequests.changes(device, "item_history").stream()
            .map(ItemHistorySyncTest::fields)
            .filter(row -> row.get("listId").equals(listId.toString()))
            .filter(row -> row.get("name").equals(name))
            .toList();
    assertThat(rows).hasSize(1);
    return rows.get(0);
  }
}
