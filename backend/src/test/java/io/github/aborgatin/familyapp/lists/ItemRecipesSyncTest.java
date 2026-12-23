package io.github.aborgatin.familyapp.lists;

import static io.github.aborgatin.familyapp.ListOperations.add;
import static io.github.aborgatin.familyapp.ListOperations.addForRecipe;
import static io.github.aborgatin.familyapp.ListOperations.category;
import static io.github.aborgatin.familyapp.ListOperations.done;
import static io.github.aborgatin.familyapp.ListOperations.forRecipe;
import static io.github.aborgatin.familyapp.ListOperations.itemRecipeId;
import static io.github.aborgatin.familyapp.ListOperations.list;
import static io.github.aborgatin.familyapp.ListOperations.takeBack;
import static io.github.aborgatin.familyapp.ListOperations.typed;
import static io.github.aborgatin.familyapp.ListOperations.untick;
import static io.github.aborgatin.familyapp.RecipeOperations.recipe;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Which Recipes an Item was added for (spec #218, ticket #256): the {@code item_recipe} table of
 * the push and pull, and × on a Recipe's chip, a delete of its links, which takes an open Item back
 * only when nothing else asked for it, in whatever order two devices' changes arrive.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class ItemRecipesSyncTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  Browser boris;
  final UUID groceries = UUID.randomUUID();
  final UUID onion = UUID.randomUUID();
  final UUID borsch = UUID.randomUUID();
  final UUID plov = UUID.randomUUID();

  @BeforeEach
  void aSharedShoppingList() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    SyncRequests.pushApplied(anna, list(groceries, "Супермаркет", "SHOPPING", "SHARED"));
  }

  Map<String, Object> item(Browser device) throws Exception {
    return SyncRequests.fields(device, "item", onion);
  }

  /** The Recipes whose links on the onion a first pull has. */
  List<Object> recipesOf(Browser device) throws Exception {
    return SyncRequests.changes(device, "item_recipe").stream()
        .map(SyncRequests::fieldsOf)
        .filter(fields -> onion.toString().equals(fields.get("itemId")))
        .map(fields -> fields.get("recipeId"))
        .toList();
  }

  void onionForBorsch() throws Exception {
    SyncRequests.pushApplied(anna, addForRecipe(onion, groceries, "Лук", borsch));
  }

  @Test
  void aRecipesItemComesWithItsLinkAndIsNotTyped() throws Exception {
    onionForBorsch();

    assertThat(SyncRequests.fields(boris, "item_recipe", itemRecipeId(onion, borsch)))
        .containsExactlyInAnyOrderEntriesOf(
            Map.of("itemId", onion.toString(), "recipeId", borsch.toString()));
    assertThat(item(boris)).containsEntry("typed", false).containsEntry("description", null);
  }

  @Test
  void anItemAddedAnyOtherWayIsTyped() throws Exception {
    SyncRequests.pushApplied(anna, add(onion, groceries, "Лук"));

    assertThat(item(boris)).containsEntry("typed", true);
  }

  @Test
  void takingBackDeletesAnOpenItemThatIsThereOnlyForTheRecipe() throws Exception {
    onionForBorsch();
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));

    SyncRequests.pushApplied(boris, takeBack(onion, borsch));

    assertThat(item(anna)).isNull();
    assertThat(recipesOf(anna)).isEmpty();
    assertThat(SyncRequests.change(anna, before, "item", onion)).containsEntry("deleted", true);
    assertThat(SyncRequests.change(anna, before, "item_recipe", itemRecipeId(onion, borsch)))
        .containsEntry("deleted", true);
  }

  @Test
  void aRenamedItemStaysWithItsRecipe() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(
        boris, SyncRequests.upsert("item", onion, "{\"text\":\"Красный лук\"}"));

    SyncRequests.pushApplied(anna, takeBack(onion, borsch));

    assertThat(item(boris)).isNull();
  }

  @Test
  void takingBackLeavesAnItemTypedBeforeTheRecipe() throws Exception {
    SyncRequests.pushApplied(anna, add(onion, groceries, "Лук"));
    SyncRequests.pushApplied(boris, forRecipe(onion, borsch));
    assertThat(recipesOf(anna)).containsExactly(borsch.toString());

    SyncRequests.pushApplied(boris, takeBack(onion, borsch));

    assertThat(item(anna)).containsEntry("text", "Лук");
    assertThat(recipesOf(anna)).isEmpty();
  }

  /**
   * Boris's × and Anna's change to the same open Item, each made offline without having seen the
   * other's: whichever arrives first, the Item is there after both, on both devices.
   */
  void isThereAfterBoth(boolean takenBackFirst, String annasChange) throws Exception {
    onionForBorsch();
    long seen = SyncRequests.version(SyncRequests.pull(boris, 0));

    if (takenBackFirst) {
      SyncRequests.pushApplied(boris, takeBack(onion, borsch));
      assertThat(item(anna)).isNull();
      SyncRequests.pushApplied(anna, annasChange);
    } else {
      SyncRequests.pushApplied(anna, annasChange);
      seen = SyncRequests.version(SyncRequests.pull(boris, seen));
      SyncRequests.pushApplied(boris, takeBack(onion, borsch));
    }

    assertThat(item(anna)).containsEntry("text", "Лук");
    // Boris's device took the Item off its own copy: the pull brings it back.
    assertThat(SyncRequests.change(boris, seen, "item", onion)).containsEntry("deleted", false);
    assertThat(recipesOf(anna)).doesNotContain(borsch.toString());
  }

  @ParameterizedTest(name = "× arrives first: {0}")
  @ValueSource(booleans = {true, false})
  void anItemAMemberTypedMeanwhileStays(boolean takenBackFirst) throws Exception {
    isThereAfterBoth(takenBackFirst, typed(onion));
    assertThat(item(anna)).containsEntry("typed", true).containsEntry("done", false);
  }

  @ParameterizedTest(name = "× arrives first: {0}")
  @ValueSource(booleans = {true, false})
  void anItemAnotherRecipeNeedsMeanwhileStays(boolean takenBackFirst) throws Exception {
    isThereAfterBoth(takenBackFirst, forRecipe(onion, plov));
    assertThat(recipesOf(boris)).containsExactly(plov.toString());

    SyncRequests.pushApplied(boris, takeBack(onion, plov));
    assertThat(item(anna)).isNull();
  }

  @ParameterizedTest(name = "× arrives first: {0}")
  @ValueSource(booleans = {true, false})
  void anItemBoughtMeanwhileStaysBought(boolean takenBackFirst) throws Exception {
    isThereAfterBoth(takenBackFirst, done(onion, true));
    assertThat(item(anna)).containsEntry("done", true);

    // No Recipe's any more: put back on the List, it is a Member's.
    SyncRequests.pushApplied(anna, done(onion, false), forRecipe(onion, plov));
    SyncRequests.pushApplied(boris, takeBack(onion, plov));
    assertThat(item(anna)).containsEntry("done", false);
  }

  @Test
  void bothMembersTakingBackOneOfItsTwoRecipesEachTakeItBack() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(anna, forRecipe(onion, plov));

    // Each saw the other's Recipe still there, so left the Item on its own copy.
    SyncRequests.pushApplied(anna, takeBack(onion, borsch));
    assertThat(item(boris)).isNotNull();
    SyncRequests.pushApplied(boris, takeBack(onion, plov));

    assertThat(item(anna)).isNull();
  }

  /** The onion is there for both Recipes, which exist, unlike in the other tests. */
  void onionForTwoSavedRecipes() throws Exception {
    SyncRequests.pushApplied(anna, recipe(borsch, "Борщ"), recipe(plov, "Плов"));
    onionForBorsch();
    SyncRequests.pushApplied(anna, forRecipe(onion, plov));
  }

  @Test
  void aDeletedRecipeHoldsNoItemAgainstAnothersTakingBack() throws Exception {
    onionForTwoSavedRecipes();
    SyncRequests.pushApplied(anna, SyncRequests.delete("recipe", plov));
    assertThat(item(boris)).as("deleting a Recipe leaves its Items").isNotNull();

    SyncRequests.pushApplied(boris, takeBack(onion, borsch));

    assertThat(item(anna)).isNull();
  }

  @Test
  void deletingTheRecipeAnItemStayedForLeavesItOnTheList() throws Exception {
    onionForTwoSavedRecipes();
    SyncRequests.pushApplied(boris, takeBack(onion, borsch));
    assertThat(item(anna)).isNotNull();

    SyncRequests.pushApplied(anna, SyncRequests.delete("recipe", plov));

    assertThat(item(boris)).containsEntry("text", "Лук").containsEntry("typed", false);
  }

  @Test
  void undoBringsBackAnItemADeletedRecipeAlsoNeededAndItCanBeTakenBackAgain() throws Exception {
    onionForTwoSavedRecipes();
    SyncRequests.pushApplied(anna, SyncRequests.delete("recipe", plov));
    SyncRequests.pushApplied(boris, takeBack(onion, borsch));

    SyncRequests.pushApplied(
        boris, SyncRequests.upsert("item", onion, "{\"typed\":false}"), forRecipe(onion, borsch));
    assertThat(item(anna)).containsEntry("text", "Лук");
    SyncRequests.pushApplied(boris, takeBack(onion, borsch));

    assertThat(item(anna)).isNull();
  }

  @Test
  void aLateLinkToADeletedRecipeBringsNothingBack() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(
        anna, recipe(plov, "Плов"), SyncRequests.delete("recipe", plov), takeBack(onion, borsch));

    // Made offline, before that device heard of either.
    SyncRequests.pushApplied(boris, forRecipe(onion, plov));

    assertThat(item(anna)).isNull();
  }

  @Test
  void undoBringsBackTheItemAsItWasAndItsLink() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("item", onion, "{\"description\":\"красный\"}"));
    Map<String, Object> before = item(boris);
    SyncRequests.pushApplied(anna, takeBack(onion, borsch));

    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("item", onion, "{\"typed\":false}"), forRecipe(onion, borsch));

    assertThat(item(boris)).isEqualTo(before);
    assertThat(recipesOf(boris)).containsExactly(borsch.toString());
    SyncRequests.pushApplied(boris, takeBack(onion, borsch));
    assertThat(item(anna)).isNull();
  }

  @Test
  void undoKeepsAnItemTypedMeanwhileTyped() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(boris, typed(onion));

    SyncRequests.pushApplied(
        anna,
        takeBack(onion, borsch),
        SyncRequests.upsert("item", onion, "{\"typed\":false}"),
        forRecipe(onion, borsch),
        takeBack(onion, borsch));

    assertThat(item(boris)).containsEntry("typed", true);
  }

  @Test
  void anItemAMemberDeletedStaysDeleted() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(boris, SyncRequests.delete("item", onion));
    assertThat(recipesOf(anna)).isEmpty();

    SyncRequests.push(anna, forRecipe(onion, plov), forRecipe(onion, borsch), typed(onion))
        .andExpect(jsonPath("$.results[*].status", contains("ignored", "ignored", "ignored")));
    assertThat(item(anna)).isNull();
  }

  @Test
  void anItemTakenBackThenDeletedByAMemberIsNotUndone() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(anna, takeBack(onion, borsch));
    SyncRequests.push(boris, SyncRequests.delete("item", onion));

    SyncRequests.push(
            anna, SyncRequests.upsert("item", onion, "{\"typed\":false}"), forRecipe(onion, borsch))
        .andExpect(jsonPath("$.results[*].status", contains("ignored", "ignored")));
    assertThat(item(boris)).isNull();
  }

  @Test
  void anItemTakenBackIsNotBroughtBackByAnyOtherChange() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(anna, takeBack(onion, borsch));

    SyncRequests.push(boris, SyncRequests.upsert("item", onion, "{\"text\":\"Шалот\"}"))
        .andExpect(jsonPath("$.results[*].status", contains("ignored")));
    assertThat(item(boris)).isNull();
  }

  /** «Отменить» after the other Member, offline, changed the Item without having seen the ×. */
  @ParameterizedTest(name = "× arrives first: {0}")
  @ValueSource(booleans = {true, false})
  void undoKeepsWhatTheOtherMemberChangedMeanwhile(boolean takenBackFirst) throws Exception {
    UUID vegetables = UUID.randomUUID();
    onionForBorsch();
    SyncRequests.pushApplied(anna, category(vegetables, groceries, "Овощи", 1));
    String borisChanges =
        SyncRequests.upsert(
            "item",
            onion,
            "{\"text\":\"Шалот\",\"description\":\"мелкий\",\"categoryId\":\"%s\"}"
                .formatted(vegetables));

    SyncRequests.push(anna, takenBackFirst ? takeBack(onion, borsch) : borisChanges);
    SyncRequests.push(boris, takenBackFirst ? borisChanges : takeBack(onion, borsch));
    assertThat(item(boris)).isNull();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("item", onion, "{\"typed\":false}"), forRecipe(onion, borsch));

    assertThat(item(boris))
        .containsEntry("text", "Шалот")
        .containsEntry("description", "мелкий")
        .containsEntry("categoryId", vegetables.toString())
        .containsEntry("typed", false);
    assertThat(recipesOf(boris)).containsExactly(borsch.toString());
  }

  @Test
  void openedAgainForAnotherRecipeItIsThatRecipesOnly() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(boris, typed(onion), done(onion, true));

    SyncRequests.pushApplied(anna, openedAgain(false), forRecipe(onion, plov));

    assertThat(recipesOf(boris)).containsExactly(plov.toString());
    SyncRequests.pushApplied(boris, takeBack(onion, plov));
    assertThat(item(anna)).isNull();
  }

  @Test
  void openedAgainByTypingItIsNoRecipes() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(boris, done(onion, true));

    SyncRequests.pushApplied(anna, openedAgain(true));

    assertThat(recipesOf(boris)).isEmpty();
    assertThat(item(boris)).containsEntry("typed", true);
  }

  @Test
  void untickingABoughtItemLeavesItWithItsRecipe() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(boris, done(onion, true), untick(onion));

    assertThat(recipesOf(anna)).containsExactly(borsch.toString());
    SyncRequests.pushApplied(boris, takeBack(onion, borsch));
    assertThat(item(anna)).isNull();
  }

  @Test
  void aBoughtItemOpenedByAnAppFromBeforeRecipesIsTyped() throws Exception {
    onionForBorsch();

    // That app opens a bought Item the same way for its name typed again and for a tick taken off.
    SyncRequests.pushApplied(boris, done(onion, true), done(onion, false));

    assertThat(item(anna)).containsEntry("typed", true);
    assertThat(recipesOf(anna)).isEmpty();
  }

  @Test
  void aStaleOpeningAgainForARecipeKeepsWhatIsThereForOthers() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(boris, done(onion, true));
    long annaSaw = SyncRequests.version(SyncRequests.pull(anna, 0));
    // A mistaken tick, taken off again: Anna, offline, still sees it bought.
    SyncRequests.pushApplied(boris, untick(onion));

    SyncRequests.pushApplied(anna, openedAgain(false), forRecipe(onion, plov));

    // Her device dropped Борщ's link from its own copy: the pull brings it back.
    assertThat(SyncRequests.change(anna, annaSaw, "item_recipe", itemRecipeId(onion, borsch)))
        .containsEntry("deleted", false);
    SyncRequests.pushApplied(anna, takeBack(onion, plov));
    assertThat(item(boris)).isNotNull();
    assertThat(recipesOf(boris)).containsExactly(borsch.toString());
  }

  @Test
  void aStaleOpeningAgainForARecipeNeverMakesATypedItemTheRecipes() throws Exception {
    onionForBorsch();
    SyncRequests.pushApplied(boris, done(onion, true));
    // Boris typed it again; Anna, offline, still sees it bought.
    SyncRequests.pushApplied(boris, openedAgain(true));

    SyncRequests.pushApplied(anna, openedAgain(false), forRecipe(onion, plov));
    SyncRequests.pushApplied(anna, takeBack(onion, plov));

    assertThat(item(boris)).containsEntry("typed", true).containsEntry("done", false);
  }

  @Test
  void anItemBroughtBackAfterItsCategoryWasDeletedHasNone() throws Exception {
    UUID vegetables = UUID.randomUUID();
    onionForBorsch();
    SyncRequests.pushApplied(
        anna,
        category(vegetables, groceries, "Овощи", 1),
        SyncRequests.upsert("item", onion, "{\"categoryId\":\"%s\"}".formatted(vegetables)),
        takeBack(onion, borsch),
        SyncRequests.delete("category", vegetables),
        forRecipe(onion, borsch));

    assertThat(item(boris)).containsEntry("categoryId", null);
  }

  @Test
  void aDeletedListTakesItsLinksAndNothingBringsThemBack() throws Exception {
    UUID beef = UUID.randomUUID();
    onionForBorsch();
    SyncRequests.pushApplied(anna, addForRecipe(beef, groceries, "Говядина", borsch));
    SyncRequests.pushApplied(anna, takeBack(beef, borsch));
    SyncRequests.pushApplied(anna, SyncRequests.delete("list", groceries));

    assertThat(SyncRequests.changes(anna, "item_recipe")).isEmpty();
    SyncRequests.push(anna, forRecipe(beef, borsch), typed(beef), done(beef, true))
        .andExpect(jsonPath("$.results[*].status", contains("ignored", "ignored", "ignored")));
    assertThat(SyncRequests.changes(anna, "item")).isEmpty();
  }

  @Test
  void aPrivateListsLinksNeverReachTheOtherMember() throws Exception {
    UUID secret = UUID.randomUUID();
    UUID link = itemRecipeId(onion, borsch);
    SyncRequests.pushApplied(boris, list(secret, "Подарки", "SHOPPING", "PRIVATE"));
    long since = SyncRequests.version(SyncRequests.pull(anna, 0));
    SyncRequests.pushApplied(boris, addForRecipe(onion, secret, "Лук", borsch));

    assertThat(recipesOf(boris)).containsExactly(borsch.toString());
    assertThat(SyncRequests.change(anna, 0, "item_recipe", link)).isNull();
    assertThat(SyncRequests.change(anna, since, "item_recipe", link))
        .containsEntry("deleted", true)
        .doesNotContainKey("fields");
    SyncRequests.push(
            anna, forRecipe(onion, plov), forRecipe(onion, borsch), takeBack(onion, borsch))
        .andExpect(
            jsonPath(
                "$.results[*].code",
                contains("list.not_found", "list.not_found", "list.not_found")));
    assertThat(recipesOf(boris)).containsExactly(borsch.toString());
  }

  @Test
  void aListMadePrivateTakesItsLinksFromTheOtherMemberUntilItIsSharedAgain() throws Exception {
    UUID link = itemRecipeId(onion, borsch);
    onionForBorsch();
    long shared = SyncRequests.version(SyncRequests.pull(boris, 0));

    SyncRequests.pushApplied(anna, visibility("PRIVATE"));

    assertThat(SyncRequests.change(boris, shared, "item_recipe", link))
        .containsEntry("deleted", true)
        .doesNotContainKey("fields");
    assertThat(recipesOf(boris)).isEmpty();
    assertThat(recipesOf(anna)).containsExactly(borsch.toString());
    long hidden = SyncRequests.version(SyncRequests.pull(boris, shared));

    SyncRequests.pushApplied(anna, visibility("SHARED"));

    assertThat(SyncRequests.change(boris, hidden, "item_recipe", link))
        .containsEntry("deleted", false);
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "{\"itemId\":\"%1$s\"}", "{\"recipeId\":\"%2$s\"}"})
  void aLinkNeedsItsItemAndItsRecipe(String fields) throws Exception {
    onionForBorsch();

    SyncRequests.push(
            anna,
            SyncRequests.upsert(
                "item_recipe", itemRecipeId(onion, plov), fields.formatted(onion, plov)))
        .andExpect(jsonPath("$.results[*].code", contains("validation.failed")));
  }

  @Test
  void aLinkHasTheIdOfItsItemAndRecipeAndIsOfAShoppingList() throws Exception {
    UUID todo = UUID.randomUUID();
    UUID call = UUID.randomUUID();
    onionForBorsch();
    SyncRequests.pushApplied(anna, list(todo, "Дела", "TODO", "SHARED"), add(call, todo, "Звонок"));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(
                "item_recipe",
                UUID.randomUUID(),
                "{\"itemId\":\"%s\",\"recipeId\":\"%s\"}".formatted(onion, plov)),
            forRecipe(call, plov))
        .andExpect(
            jsonPath(
                "$.results[*].params.errors[0].code", contains("value.invalid", "value.invalid")));
  }

  @Test
  void aRepeatedPushLeavesTheSameState() throws Exception {
    List<String> twice = new ArrayList<>();
    for (int time = 0; time < 2; time++) {
      twice.addAll(Stream.of(addForRecipe(onion, groceries, "Лук", borsch)).toList());
      twice.add(forRecipe(onion, plov));
      twice.add(takeBack(onion, plov));
    }

    SyncRequests.push(anna, twice.toArray(String[]::new));

    assertThat(recipesOf(boris)).containsExactly(borsch.toString());
    assertThat(item(boris)).containsEntry("typed", false);
  }

  private String visibility(String visibility) {
    return SyncRequests.upsert("list", groceries, "{\"visibility\":\"%s\"}".formatted(visibility));
  }

  /** A bought Item added again, by typing its name or for a Recipe. */
  private String openedAgain(boolean typed) {
    return SyncRequests.upsert("item", onion, "{\"done\":false,\"typed\":%s}".formatted(typed));
  }
}
