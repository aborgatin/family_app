package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.lists.ItemNames;
import io.github.aborgatin.familyapp.lists.ShoppingLists;
import io.github.aborgatin.familyapp.mcp.imports.AssistantImports.CreatedAs;
import io.github.aborgatin.familyapp.mcp.imports.AssistantImports.ImportedRecord;
import io.github.aborgatin.familyapp.mcp.server.AssistantWrites.Target;
import io.github.aborgatin.familyapp.recipes.RecipeFields;
import io.github.aborgatin.familyapp.recipes.Recipes;
import io.github.aborgatin.familyapp.recipes.Recipes.RecipeView;
import io.github.aborgatin.familyapp.sync.Write;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * The Recipes write tools (spec #218, tickets #254, #256): {@code create_recipe}, {@code
 * update_recipe} and {@code add_recipe_to_shopping}. Each call is one {@code sync.Writes} push as
 * the Member, through the calling Assistant, so every rule of the tables applies, and one row of
 * the Assistant actions log, in one transaction under the {@link SyncLock}. None deletes a Recipe.
 */
@Component
class RecipeWrites {

  /** The sync table of Recipes, and of an import's records that are Recipes. */
  static final String TABLE = "recipe";

  /** What an import's record of a Recipe is counted and answered as. */
  static final String KIND = "recipe";

  private static final String CREATE_RECIPE = "create_recipe";

  static final String ADD_RECIPE_TO_SHOPPING = "add_recipe_to_shopping";

  /** The fields handed to the push as the call sent them; the table checks them. */
  private static final List<String> PLAIN_FIELDS =
      List.of("name", "minutes", "servings", "source", "note", "makeAhead", "kcal", "protein");

  private final AssistantWrites writes;
  private final Recipes recipes;
  private final ShoppingLists shoppingLists;
  private final RecipeReads reads;
  private final AppUrls urls;

  RecipeWrites(
      AssistantWrites writes,
      Recipes recipes,
      ShoppingLists shoppingLists,
      RecipeReads reads,
      AppUrls urls) {
    this.writes = writes;
    this.recipes = recipes;
    this.shoppingLists = shoppingLists;
    this.reads = reads;
    this.urls = urls;
  }

  /**
   * {@code create_recipe(name, …, importId?, dryRun?)}: a new Recipe, in «Сохранённые». In an
   * import, a Recipe the import created with the same name (trimmed, ignoring case) and source is
   * answered with {@code existing: true} and nothing is written, so an import can be run again: one
   * a Member changed since as it is now, one deleted since with {@code deleted: true} and no {@code
   * recipe}. {@code dryRun} runs the same checks and push, then rolls back.
   */
  @Transactional
  Map<String, Object> createRecipe(ToolArguments arguments) {
    Map<String, Object> fields = fields(arguments);
    String name = arguments.requiredText("name");
    fields.put("name", name);
    String importId = arguments.importId("importId");
    boolean dryRun = arguments.flag("dryRun", false);
    String source = arguments.optionalText("source");
    UUID memberId = writes.lockedMember();
    if (importId != null) {
      List<UUID> same =
          writes.importedRecipes(memberId, importId).stream()
              .filter(record -> createdAs(record, name, source))
              .map(ImportedRecord::id)
              .toList();
      if (!same.isEmpty()) {
        // One deleted before V51 may have been created again: then it is there.
        Optional<RecipeView> there =
            same.stream().flatMap(id -> recipes.byId(id).stream()).findFirst();
        return created(there.map(reads::answer).orElse(null), true, dryRun, importId);
      }
    }
    UUID id = UUID.randomUUID();
    List<Write> toWrite = List.of(Write.upsert(TABLE, id, fields));
    if (importId == null) {
      writes.push(memberId, toWrite);
    } else {
      writes.pushQuietly(memberId, toWrite);
    }
    RecipeView recipe = reads.view(id);
    Map<String, Object> answer = reads.answer(recipe);
    if (dryRun) {
      TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
      // It is not there, so nothing may use its id or link.
      answer.put("id", null);
      answer.put("url", null);
    } else if (importId == null) {
      writes.log(
          memberId,
          CREATE_RECIPE,
          Summaries.recipeCreated(recipe.name()),
          Target.recipe(id),
          urls.recipe(id));
    } else {
      writes.logImport(
          memberId,
          importId,
          List.of(
              new ImportedRecord(
                  TABLE,
                  id,
                  KIND,
                  recipe.version(),
                  new CreatedAs(recipe.name(), recipe.source()))),
          CREATE_RECIPE,
          Summaries::imported,
          urls.recipes());
    }
    return created(answer, false, dryRun, importId);
  }

  private static boolean createdAs(ImportedRecord record, String name, @Nullable String source) {
    CreatedAs createdAs = record.createdAs();
    return createdAs != null
        && Names.same(createdAs.name(), name)
        && Objects.equals(createdAs.source(), source);
  }

  /** The answer; no {@code recipe}: it is {@code existing}, but a Member deleted it. */
  private static Map<String, Object> created(
      @Nullable Map<String, Object> recipe,
      boolean existing,
      boolean dryRun,
      @Nullable String importId) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("dryRun", dryRun);
    answer.put("importId", importId);
    answer.put("existing", existing);
    answer.put("deleted", recipe == null);
    answer.put("recipe", recipe);
    return answer;
  }

  /**
   * {@code update_recipe(recipeId, …)}: only the fields the call carries, {@code null} clearing an
   * optional one; {@code favourite} moves it between the tabs. Nothing to change writes and logs
   * nothing.
   */
  @Transactional
  Map<String, Object> updateRecipe(ToolArguments arguments) {
    UUID id = arguments.requiredUuid("recipeId");
    Map<String, Object> fields = fields(arguments);
    UUID memberId = writes.lockedMember();
    RecipeView before = reads.view(id);
    boolean onlyMoves = fields.isEmpty();
    if (arguments.has("favourite")
        && !Boolean.valueOf(before.favourite()).equals(arguments.raw("favourite"))) {
      fields.put("favourite", arguments.raw("favourite"));
    }
    if (fields.isEmpty()) {
      return reads.answer(before);
    }
    writes.push(memberId, List.of(Write.upsert(TABLE, id, fields)));
    RecipeView recipe = reads.view(id);
    writes.log(
        memberId,
        "update_recipe",
        onlyMoves
            ? Summaries.recipeMoved(recipe.name(), recipe.favourite())
            : Summaries.recipeChanged(recipe.name()),
        Target.recipe(id),
        urls.recipe(id));
    return reads.answer(recipe);
  }

  /**
   * {@code add_recipe_to_shopping(recipeId, listId, names?, dryRun?)}: «В покупки», by the sheet's
   * rules ({@link ShoppingLists}). Without {@code names} it takes what is not usually at home; with
   * them those of the Recipe's names, one usually at home too, which teaches «Обычно есть дома»
   * nothing. A second call finds all of it there, and writes and logs nothing.
   */
  @Transactional
  Map<String, Object> addToShopping(ToolArguments arguments) {
    UUID recipeId = arguments.requiredUuid("recipeId");
    UUID listId = arguments.requiredUuid("listId");
    Optional<List<String>> wanted = arguments.someTexts("names", RecipeFields.ENTRIES_MAX);
    boolean dryRun = arguments.flag("dryRun", false);
    UUID memberId = writes.lockedMember();
    RecipeView recipe = reads.view(recipeId);

    // Each name once, by its first spelling, in the Recipe's order.
    Map<String, String> names = new LinkedHashMap<>();
    recipe
        .ingredients()
        .forEach(
            ingredient ->
                names.putIfAbsent(ItemNames.key(ingredient.name()), ingredient.name().trim()));
    Set<String> atHome = recipes.usuallyAtHome();
    Set<String> taken =
        wanted
            .map(told -> told.stream().map(ItemNames::key).collect(Collectors.toSet()))
            .orElseGet(
                () ->
                    names.keySet().stream()
                        .filter(key -> !atHome.contains(key))
                        .collect(Collectors.toSet()));
    ShoppingLists.Plan plan =
        shoppingLists.planForRecipe(memberId, listId, recipeId, valuesOf(names, taken::contains));
    if (!dryRun && !plan.writes().isEmpty()) {
      writes.push(memberId, plan.writes());
      writes.log(
          memberId,
          ADD_RECIPE_TO_SHOPPING,
          Summaries.recipeToShopping(
              recipe.name(), plan.added().size(), plan.alreadyOpen().size(), plan.listName()),
          Target.list(listId),
          urls.list(listId));
    }

    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("dryRun", dryRun);
    answer.put(
        "recipe",
        Map.of("id", recipeId.toString(), "name", recipe.name(), "url", urls.recipe(recipeId)));
    answer.put(
        "list", Map.of("id", listId.toString(), "name", plan.listName(), "url", urls.list(listId)));
    answer.put("added", plan.added().stream().map(item -> added(listId, item, dryRun)).toList());
    answer.put("alreadyOpen", plan.alreadyOpen());
    answer.put(
        "usuallyAtHome", valuesOf(names, key -> atHome.contains(key) && !taken.contains(key)));
    answer.put(
        "notInRecipe",
        wanted.orElse(List.of()).stream()
            .filter(name -> !names.containsKey(ItemNames.key(name)))
            .toList());
    return answer;
  }

  private static List<String> valuesOf(Map<String, String> names, Predicate<String> keys) {
    return names.entrySet().stream()
        .filter(name -> keys.test(name.getKey()))
        .map(Map.Entry::getValue)
        .toList();
  }

  private Map<String, Object> added(UUID listId, ShoppingLists.Added item, boolean dryRun) {
    Map<String, Object> answer = new LinkedHashMap<>();
    // It may not be there after a dryRun, so nothing may use its id or link.
    answer.put("id", dryRun ? null : item.itemId().toString());
    answer.put("name", item.name());
    answer.put("category", item.category());
    answer.put("url", dryRun ? null : urls.item(listId, item.itemId()));
    return answer;
  }

  /** The fields of the {@code recipe} table the call carries, all but {@code favourite}. */
  private static Map<String, Object> fields(ToolArguments arguments) {
    Map<String, Object> fields = new HashMap<>();
    for (String field : PLAIN_FIELDS) {
      if (arguments.has(field)) {
        fields.put(field, arguments.raw(field));
      }
    }
    if (arguments.has("ingredients")) {
      fields.put(
          "ingredients",
          arguments.optionalObjects("ingredients", RecipeFields.ENTRIES_MAX).stream()
              .map(RecipeWrites::ingredient)
              .toList());
    }
    if (arguments.has("steps")) {
      fields.put(
          "steps",
          arguments.texts("steps", RecipeFields.ENTRIES_MAX).stream()
              .map(text -> Map.of("id", UUID.randomUUID().toString(), "text", text))
              .toList());
    }
    return fields;
  }

  private static Map<String, Object> ingredient(ToolArguments arguments) {
    Map<String, Object> ingredient = new HashMap<>();
    ingredient.put("id", UUID.randomUUID().toString());
    ingredient.put("name", arguments.requiredText("name"));
    ingredient.put("amount", arguments.decimal("amount").orElse(null));
    ingredient.put("unit", arguments.optionalText("unit"));
    ingredient.put("remark", arguments.optionalText("remark"));
    return ingredient;
  }
}
