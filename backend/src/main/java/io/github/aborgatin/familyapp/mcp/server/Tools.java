package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.ideas.IdeaStatus;
import io.github.aborgatin.familyapp.lessons.CourseOverview;
import io.github.aborgatin.familyapp.lessons.Currency;
import io.github.aborgatin.familyapp.links.SavedLink;
import io.github.aborgatin.familyapp.mcp.oauth.Scopes;
import io.github.aborgatin.familyapp.medical.DocumentUploads;
import io.github.aborgatin.familyapp.recipes.RecipeCovers;
import io.github.aborgatin.familyapp.recipes.RecipeFields;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.transport.WebMvcStatelessServerTransport;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpStatelessServerTransport;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * The MCP server's tools (spec #167 "Tools") and its scoped transport. Spring AI builds the
 * stateless server from these beans and the properties under {@code spring.ai.mcp.server} (the
 * name, the server instructions). Results are JSON text; errors are {@link ToolErrors}.
 */
@ConditionalOnWebApplication
@Configuration(proxyBeanMethods = false)
class Tools {

  private static final McpSchema.JsonSchema NO_ARGUMENTS =
      new McpSchema.JsonSchema("object", Map.of(), List.of(), false, null, null);

  private final JsonText text;
  private final ToolErrors errors;

  Tools(JsonText text, ToolErrors errors) {
    this.text = text;
    this.errors = errors;
  }

  private static final Map<String, Object> KIND =
      Map.of(
          "type",
          "string",
          "enum",
          List.of("shopping", "todo", "wish"),
          "description",
          "Only lists of this kind.");

  private static final Map<String, Object> IDEA_STATUS =
      Map.of(
          "type",
          "string",
          "enum",
          Arrays.stream(IdeaStatus.values()).map(IdeaStatus::wire).toList());

  private static final Map<String, Object> UUID_TEXT = Map.of("type", "string", "format", "uuid");

  private static final Map<String, Object> PERSON =
      Map.of(
          "type",
          "string",
          "description",
          "Whose Medical card: \"me\" (the Member's own) or a child's id (see get_family).");
  private static final Map<String, Object> NULLABLE_UUID =
      Map.of("type", List.of("string", "null"), "format", "uuid");
  private static final Map<String, Object> NULLABLE_TEXT =
      Map.of("type", List.of("string", "null"));

  /**
   * Wraps the transport Spring AI made for {@code /mcp}; the server is built on this one. It reads
   * each tool's scope from the tools' definitions.
   */
  @Bean
  @Primary
  McpStatelessServerTransport scopedMcpTransport(
      WebMvcStatelessServerTransport transport,
      ToolCallLimits limits,
      Members members,
      ObjectProvider<List<SyncToolSpecification>> tools) {
    return new ScopedTransport(
        transport,
        limits,
        members,
        new ToolScopes(
            tools.orderedStream().flatMap(List::stream).map(SyncToolSpecification::tool).toList()),
        errors);
  }

  @Bean
  List<SyncToolSpecification> familyTools(
      Whoami whoami, FamilyRead family, ListReads lists, GoalReads goals) {
    return List.of(
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "whoami",
                "Who am I",
                "The signed-in Member (whom you act as), today's date in the app (YYYY-MM-DD),"
                    + " the family's Members and Children by name, whether «Цели и сферы»"
                    + " (Goals) is on, and the Medical permissions of this connection. Call it"
                    + " first.",
                NO_ARGUMENTS),
            arguments -> whoami.answer()),
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "get_family",
                "Family",
                "The family: adults (the Members) and children with birthday (YYYY-MM-DD), age,"
                    + " color, avatar and their latest profile field values (shoe size, allergies"
                    + " and the like, each with the field's id), each child with the url of their"
                    + " page; childFields lists every profile field with its id, for"
                    + " set_child_field.",
                NO_ARGUMENTS),
            arguments -> family.answer()),
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "list_lists",
                "Lists",
                "The lists the Member sees: id, name, kind (shopping, todo, wish), visibility"
                    + " (private, shared), the child of a child's list, how many items are open"
                    + " and done, and the url. Goal lists are not here (see get_upcoming).",
                schema(Map.of("kind", KIND))),
            lists::listLists),
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "get_list",
                "List",
                "One list with its items: name, description, due date (YYYY-MM-DD) and time"
                    + " (HH:mm), assignee, repeat, done (by whom, date and time) and url. A"
                    + " shopping list's items are grouped by category in store order; «Без"
                    + " категории» holds those without one. Done items only with includeDone. A"
                    + " Goal list (a Goal's steps) only while «Цели и сферы» is on (goals.disabled"
                    + " otherwise).",
                schema(
                    Map.of(
                        "listId",
                        Map.of("type", "string", "format", "uuid"),
                        "includeDone",
                        Map.of("type", "boolean", "default", false)),
                    List.of("listId"))),
            lists::getList),
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "get_upcoming",
                "Upcoming",
                "Open todo items with a due date up to today + days (default 7), overdue ones"
                    + " included and marked, across all lists the Member sees, soonest first."
                    + " Items of the Member's Goal lists are here while «Цели и сферы» is on,"
                    + " marked with the Goal's name. Today is the app's day (see whoami).",
                schema(
                    Map.of(
                        "days",
                        Map.of("type", "integer", "minimum", 0, "maximum", 366, "default", 7)))),
            lists::getUpcoming),
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "search_items",
                "Search items",
                "Items whose name or description contains the text, ignoring case, across all"
                    + " lists the Member sees, each with its list and, when done, by whom and when."
                    + " Open items first. Use it before adding items, to find duplicates.",
                schema(
                    Map.of(
                        "text",
                        Map.of("type", "string"),
                        "kind",
                        KIND,
                        "includeDone",
                        Map.of("type", "boolean", "default", true),
                        "limit",
                        Map.of("type", "integer", "minimum", 1, "maximum", 200, "default", 30)),
                    List.of("text"))),
            lists::searchItems),
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "get_goals_overview",
                "Goals overview",
                "The Member's «Цели и сферы» (Goals) for a year (default: this one): their Life"
                    + " areas in order with each Anchor (what a rating means in their words); the"
                    + " year's Goals with Life area, status (active, paused, achieved, dropped),"
                    + " progress kind (number, from_habit, by_tasks, none), progress (value of"
                    + " target, percent, and pace: ahead or behind yearMarker, how far through the"
                    + " year we are, in percent), its Goal list (listId, for add_items) with its"
                    + " open steps, and the url; and"
                    + " the Habits with period (day, week, month), times per period, this period's"
                    + " check-ins and the streak (periods in a row done). Only the Member's own;"
                    + " goals.disabled while «Цели и сферы» is off for them.",
                schema(
                    Map.of("year", Map.of("type", "integer", "minimum", 2000, "maximum", 2100)))),
            goals::overview),
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "get_month_review",
                "Monthly review",
                "The Member's Monthly review «Итоги месяца» of a month (YYYY-MM; default: the"
                    + " one the app's review screen opens on, the month just ended in its first 7"
                    + " days while it is not rated yet, else this month): each Life area's rating"
                    + " (1–10) with last month's and the change, what changed (Habits with their"
                    + " check-ins in the month, Goals achieved in it, Goal steps done in it), and"
                    + " the three answers: what worked, what didn't, the focus for next month."
                    + " goals.disabled while «Цели и сферы» is off for the Member.",
                schema(Map.of("month", Map.of("type", "string", "pattern", "^\\d{4}-\\d{2}$")))),
            goals::monthReview));
  }

  @Bean
  List<SyncToolSpecification> writeTools(
      ListWrites lists, ChildFieldWrite childField, GoalWrites goals) {
    return List.of(
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "create_list",
                "Create list",
                "Creates a list of the Member: kind shopping («Покупки», items by category), todo"
                    + " («TODO», with due dates and assignees) or wish («Желания»). Private by"
                    + " default, but shared for a wish list or a child's list (childId), which"
                    + " the app keeps shared. If the Member already sees a list of that kind and"
                    + " name (ignoring case), that list is returned with existing: true and"
                    + " nothing is created.",
                schema(
                    Map.of(
                        "kind",
                        Map.of("type", "string", "enum", List.of("shopping", "todo", "wish")),
                        "name",
                        Map.of("type", "string"),
                        "visibility",
                        Map.of("type", "string", "enum", List.of("private", "shared")),
                        "childId",
                        UUID_TEXT),
                    List.of("kind", "name"))),
            lists::createList),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "add_items",
                "Add items",
                "Adds up to 50 items to a list the Member sees. A name already open in the list"
                    + " (trimmed, ignoring case) is skipped and reported in skipped, so a retry"
                    + " adds nothing twice. category (shopping lists) must name an existing"
                    + " category, ignoring case; an unknown one puts the item into «Без"
                    + " категории» and is reported in unknownCategories. dueDate (YYYY-MM-DD),"
                    + " dueTime (HH:mm) and assigneeId (a Member's id, shared lists only) are for"
                    + " todo lists. The Member's own Goal lists (a Goal's steps; each Goal's"
                    + " listId in get_goals_overview) are todo lists too, while «Цели и"
                    + " сферы» is on (goals.disabled otherwise); their items never repeat.",
                schema(
                    Map.of(
                        "listId",
                        UUID_TEXT,
                        "items",
                        Map.of(
                            "type",
                            "array",
                            "minItems",
                            1,
                            "maxItems",
                            ListWrites.MAX_ITEMS,
                            "items",
                            Map.of(
                                "type",
                                "object",
                                "properties",
                                Map.of(
                                    "name", Map.of("type", "string"),
                                    "category", Map.of("type", "string"),
                                    "description", Map.of("type", "string"),
                                    "dueDate", Map.of("type", "string", "format", "date"),
                                    "dueTime", Map.of("type", "string"),
                                    "assigneeId", UUID_TEXT),
                                "required",
                                List.of("name")))),
                    List.of("listId", "items"))),
            lists::addItems),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "update_item",
                "Update item",
                "Changes an item: only the fields given change, and null clears an optional one"
                    + " (dueDate, dueTime, assigneeId, description). done: true marks it done (an"
                    + " item with a repeat then gets its next occurrence, as in the app), false"
                    + " opens it again. Also the steps of the Member's own Goals while «Цели и"
                    + " сферы» is on. Nothing can be deleted.",
                schema(
                    Map.of(
                        "itemId",
                        UUID_TEXT,
                        "done",
                        Map.of("type", "boolean"),
                        "dueDate",
                        NULLABLE_TEXT,
                        "dueTime",
                        NULLABLE_TEXT,
                        "assigneeId",
                        NULLABLE_TEXT,
                        "description",
                        NULLABLE_TEXT),
                    List.of("itemId"))),
            lists::updateItem),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "set_child_field",
                "Set child field",
                "Records a child's profile value (shoe size, allergies and the like; the fields"
                    + " and their ids are in get_family) as the app does, checked by the field's"
                    + " type (a date as YYYY-MM-DD). The same value as the latest one writes"
                    + " nothing and answers unchanged: true. An empty value clears it.",
                schema(
                    Map.of(
                        "childId",
                        UUID_TEXT,
                        "fieldId",
                        UUID_TEXT,
                        "value",
                        Map.of("type", "string")),
                    List.of("childId", "fieldId", "value"))),
            childField::setChildField),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "check_in",
                "Check in",
                "Marks one of the Member's Habits done on a day (YYYY-MM-DD; default today, the"
                    + " app's day, see whoami): the Check-in the app's habit screen shows. A day"
                    + " already checked in writes nothing and answers alreadyCheckedIn: true. Past"
                    + " days are fine, a day after tomorrow is check_in.day_out_of_range. There is no"
                    + " un-check-in. Habit ids are in get_goals_overview. goals.disabled while"
                    + " «Цели и сферы» is off for the Member.",
                schema(
                    Map.of("habitId", UUID_TEXT, "day", Map.of("type", "string", "format", "date")),
                    List.of("habitId"))),
            goals::checkIn),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "rate_month",
                "Rate month",
                "Rates the Member's Life areas (ids in get_goals_overview) for a month (YYYY-MM):"
                    + " each value a whole number 1–10. Only the month just ended or the current"
                    + " one (else area_rating.month_out_of_range), and only the Life areas the"
                    + " Member rated: the others keep their rating or none. Rating again replaces"
                    + " the value. Answers the month's review as get_month_review does."
                    + " goals.disabled while «Цели и сферы» is off for the Member.",
                schema(
                    Map.of(
                        "month",
                        Map.of("type", "string", "pattern", "^\\d{4}-\\d{2}$"),
                        "ratings",
                        Map.of(
                            "type",
                            "array",
                            "minItems",
                            1,
                            "items",
                            Map.of(
                                "type",
                                "object",
                                "properties",
                                Map.of(
                                    "lifeAreaId",
                                    UUID_TEXT,
                                    "value",
                                    Map.of("type", "integer", "minimum", 1, "maximum", 10)),
                                "required",
                                List.of("lifeAreaId", "value")))),
                    List.of("month", "ratings"))),
            goals::rateMonth),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "set_goal_value",
                "Set goal value",
                "Sets the current value of one of the Member's Goals whose progress kind is"
                    + " number («вешу 84,5», «пробежал 42 км»), in the Goal's unit; any other Goal"
                    + " is goal.not_number. Goal ids are in get_goals_overview. Answers the Goal"
                    + " with its progress. goals.disabled while «Цели и сферы» is off for the"
                    + " Member.",
                schema(
                    Map.of("goalId", UUID_TEXT, "current", Map.of("type", "number")),
                    List.of("goalId", "current"))),
            goals::setGoalValue),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "save_review_answers",
                "Save review answers",
                "Saves the Member's answers in the Monthly review «Итоги месяца» of a month"
                    + " (YYYY-MM; the month just ended or the current one): worked (what worked),"
                    + " didnt (what didn't), focus (the focus for next month). Only the answers"
                    + " given change; null clears one. Answers the month's review as"
                    + " get_month_review does. goals.disabled while «Цели и сферы» is off for the"
                    + " Member.",
                schema(
                    Map.of(
                        "month",
                        Map.of("type", "string", "pattern", "^\\d{4}-\\d{2}$"),
                        "worked",
                        NULLABLE_TEXT,
                        "didnt",
                        NULLABLE_TEXT,
                        "focus",
                        NULLABLE_TEXT),
                    List.of("month"))),
            goals::saveReviewAnswers),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "create_goal",
                "Create goal",
                "Creates one of the Member's Goals for a year (this year, or next year from"
                    + " November 1), ACTIVE, with its Goal list (its steps: add them with add_items"
                    + " into the answer's goal.listId). Only when the Member asked for it."
                    + " progressKind: number (needs start and target, unit optional: «вешу 90,"
                    + " хочу 80 кг»), from_habit (needs habitId, a Habit of the Member's, and"
                    + " target, the Check-ins in the year), by_tasks (counts the steps done) or"
                    + " none; it never changes later. lifeAreaId from get_goals_overview (none:"
                    + " «Без сферы»); Life areas can't be created here. A Goal of that year with"
                    + " the same name (ignoring case) is returned with existing: true and nothing"
                    + " is created. An argument the progress kind doesn't take (unit on a"
                    + " from_habit Goal, start on a by_tasks one, …) is validation.failed. Errors:"
                    + " goal.year_out_of_range, goal.target_equals_start, goal.habit_required."
                    + " goals.disabled while «Цели и сферы» is off for the Member.",
                schema(
                    Map.of(
                        "year",
                        Map.of("type", "integer"),
                        "name",
                        Map.of("type", "string"),
                        "why",
                        Map.of("type", "string", "description", "Why it matters («Зачем»)."),
                        "lifeAreaId",
                        UUID_TEXT,
                        "progressKind",
                        Map.of(
                            "type",
                            "string",
                            "enum",
                            List.of("number", "from_habit", "by_tasks", "none")),
                        "start",
                        Map.of("type", "number"),
                        "target",
                        Map.of("type", "number"),
                        "unit",
                        Map.of("type", "string"),
                        "habitId",
                        UUID_TEXT),
                    List.of("year", "name", "progressKind"))),
            goals::createGoal),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "update_goal",
                "Update goal",
                "Changes one of the Member's Goals (ids in get_goals_overview): only the"
                    + " arguments given change; null clears why, unit or lifeAreaId (the Goal"
                    + " moves to «Без сферы»). status active, paused, achieved (the app records"
                    + " today as the day it was achieved) or dropped. start, target and unit only"
                    + " on a number Goal, else goal.not_number; target ≠ start"
                    + " (goal.target_equals_start). For the current value use set_goal_value."
                    + " The progress kind and the year never change here (moving a Goal to"
                    + " another year is «Перенести» in the app). Answers the Goal. goals.disabled"
                    + " while «Цели и сферы» is off for the Member.",
                schema(
                    Map.of(
                        "goalId",
                        UUID_TEXT,
                        "name",
                        Map.of("type", "string"),
                        "why",
                        NULLABLE_TEXT,
                        "lifeAreaId",
                        NULLABLE_UUID,
                        "status",
                        Map.of(
                            "type",
                            "string",
                            "enum",
                            List.of("active", "paused", "achieved", "dropped")),
                        "start",
                        Map.of("type", "number"),
                        "target",
                        Map.of("type", "number"),
                        "unit",
                        NULLABLE_TEXT),
                    List.of("goalId"))),
            goals::updateGoal),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "create_habit",
                "Create habit",
                "Creates one of the Member's Habits, from today: something they mean to do"
                    + " timesPerPeriod times per period (day: 1; week: 1–7; month: 1–28, else"
                    + " habit.target_out_of_range). Only when the Member asked for it. lifeAreaId"
                    + " from get_goals_overview (none: «Без сферы»). A Habit with the same name"
                    + " (ignoring case) is returned with existing: true and nothing is created."
                    + " Answers the Habit; its id is the habitId of create_goal (from_habit) and"
                    + " check_in. goals.disabled while «Цели и сферы» is off for the Member.",
                schema(
                    Map.of(
                        "name",
                        Map.of("type", "string"),
                        "period",
                        Map.of("type", "string", "enum", List.of("day", "week", "month")),
                        "timesPerPeriod",
                        Map.of("type", "integer", "minimum", 1, "maximum", 28),
                        "lifeAreaId",
                        UUID_TEXT),
                    List.of("name", "period", "timesPerPeriod"))),
            goals::createHabit),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "update_habit",
                "Update habit",
                "Changes one of the Member's Habits (ids in get_goals_overview): only the"
                    + " arguments given change; lifeAreaId null moves it to «Без сферы». stopped:"
                    + " true stops it from today (its Streak skips the stopped days),"
                    + " false resumes it today; stopping a stopped Habit changes nothing. The"
                    + " period and times per period change only in the app. Answers the Habit."
                    + " goals.disabled while «Цели и сферы» is off for the Member.",
                schema(
                    Map.of(
                        "habitId",
                        UUID_TEXT,
                        "name",
                        Map.of("type", "string"),
                        "lifeAreaId",
                        NULLABLE_UUID,
                        "stopped",
                        Map.of("type", "boolean")),
                    List.of("habitId"))),
            goals::updateHabit));
  }

  /**
   * The Ideas tools (spec #189 "MCP tools", ticket #197), on every connection: the Assistant works
   * with «Идеи» as its Member, the writes through the same push rules as the app's.
   */
  @Bean
  List<SyncToolSpecification> ideaTools(IdeaReads reads, IdeaWrites writes) {
    return List.of(
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "list_ideas",
                "Ideas",
                "The family's Ideas «Идеи» (suggestions for the app), newest activity first: id,"
                    + " title, author, status (new «Новая», discussing «Обсуждаем», in_progress «В"
                    + " работе», done «Готово», declined «Не будем»), awaitingAnswer (a Question to"
                    + " the author the author hasn't answered yet), lastActivity ({date, time})"
                    + " and url. Only Ideas of that status, else every Idea not done or declined.",
                schema(Map.of("status", IDEA_STATUS))),
            reads::listIdeas),
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "get_idea",
                "Idea",
                "One Idea: title, details, author, via (the Assistant it was suggested through,"
                    + " else null), created ({date, time}), status, issueUrl, awaitingAnswer,"
                    + " lastActivity and its whole Discussion, oldest first: each comment's writer,"
                    + " via, date, time, text, question (a Question to the author) and declines (the"
                    + " reason it was declined). Ids are in list_ideas or the app link /ideas/<id>.",
                schema(Map.of("id", UUID_TEXT), List.of("id"))),
            reads::getIdea),
        tool(
            define(
                Scopes.FAMILY,
                Effect.APPEND,
                "add_idea",
                "Add idea",
                "Suggests an Idea for the app as the Member («Добавь идею в семейное приложение:"
                    + " …»): title in a few words (up to 120 characters), details optional (up to"
                    + " 4000). It starts «Новая»; Members with «Новые идеи» on hear of it. Answers"
                    + " the Idea as get_idea does. Each call adds one.",
                schema(
                    Map.of("title", Map.of("type", "string"), "details", Map.of("type", "string")),
                    List.of("title"))),
            writes::addIdea),
        tool(
            define(
                Scopes.FAMILY,
                Effect.APPEND,
                "comment_idea",
                "Comment on idea",
                "Writes a comment in an Idea's Discussion as the Member (up to 4000 characters)."
                    + " ask_author: true makes it a Question to the author, who gets it as a"
                    + " notification; the author can't ask themselves"
                    + " (idea.question_from_author). Answers the Idea as get_idea does. Each call"
                    + " adds one.",
                schema(
                    Map.of(
                        "id",
                        UUID_TEXT,
                        "text",
                        Map.of("type", "string"),
                        "ask_author",
                        Map.of("type", "boolean", "default", false)),
                    List.of("id", "text"))),
            writes::commentIdea),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "set_idea_status",
                "Set idea status",
                "Sets an Idea's status, its issue link, or both (at least one): issue_url any"
                    + " https:// URL; reason is required exactly when status is declined and is"
                    + " written as the comment giving the reason, as in the app. Any Member may"
                    + " set them. What the Idea already has writes nothing. Answers the Idea as"
                    + " get_idea does.",
                schema(
                    Map.of(
                        "id",
                        UUID_TEXT,
                        "status",
                        IDEA_STATUS,
                        "issue_url",
                        Map.of("type", "string", "format", "uri"),
                        "reason",
                        Map.of("type", "string")),
                    List.of("id"))),
            writes::setIdeaStatus));
  }

  /** An Assistant import's id, of the Assistant's own choosing. */
  private static final Map<String, Object> IMPORT_ID_TEXT =
      Map.of("type", "string", "maxLength", ToolArguments.MAX_IMPORT_ID);

  private static final Map<String, Object> DRY_RUN =
      Map.of(
          "type",
          "boolean",
          "default",
          false,
          "description",
          "Check everything and answer what would be created, writing nothing. Before writing"
              + " more than a few records, run them all with dryRun, show the Member the plan and"
              + " write only after they confirm.");

  private static final Map<String, Object> RECIPE_IMPORT_ID =
      described(
          IMPORT_ID_TEXT,
          "Makes this recipe part of an Assistant import «Импорт»: give every recipe of one task (a"
              + " chat full of them) the same importId of your own choosing. The log shows the"
              + " import as one row, it can be undone whole within 7 days, and it can be run again"
              + " after a break: a recipe the import already added with the same name and source is"
              + " answered with existing: true, not added twice, also when the Family renamed it"
              + " since. So give two different recipes of an import different names, and a recipe"
              + " the same name and source in every run. With deleted: true (and recipe null) the"
              + " Family deleted it since: leave it so. After undo_import a new run adds what is"
              + " gone again.");

  private static final Map<String, Object> FILE_SIZE =
      Map.of("type", "integer", "minimum", 1, "description", "The file's size in bytes.");

  private static final Map<String, Object> INGREDIENTS =
      Map.of(
          "type",
          List.of("array", "null"),
          "maxItems",
          RecipeFields.ENTRIES_MAX,
          "items",
          Map.of(
              "type",
              "object",
              "properties",
              Map.of(
                  "name",
                  Map.of(
                      "type",
                      "string",
                      "maxLength",
                      RecipeFields.INGREDIENT_NAME_MAX,
                      "description",
                      "The name as you would buy it, and nothing else: «Лук», not «2 луковицы,"
                          + " мелко нарезать». Only this name reaches a shopping list."),
                  "amount",
                  Map.of(
                      "type",
                      List.of("number", "null"),
                      "exclusiveMinimum",
                      0,
                      "maximum",
                      RecipeFields.AMOUNT_MAX,
                      "description",
                      "How much, for all the servings: 1.5."),
                  "unit",
                  optionalText(RecipeFields.UNIT_MAX, "«г», «мл», «шт», «ст. л.»."),
                  "remark",
                  optionalText(RecipeFields.REMARK_MAX, "The rest: «мелко нарезать», «по вкусу».")),
              "required",
              List.of("name")));

  /** What {@code create_recipe} and {@code update_recipe} take of a Recipe, but its name. */
  private static final Map<String, Object> RECIPE_FIELDS =
      Map.ofEntries(
          Map.entry(
              "minutes", optional(1, RecipeFields.MINUTES_MAX, "How long it takes, in minutes.")),
          Map.entry(
              "servings",
              optional(1, RecipeFields.SERVINGS_MAX, "How many servings the amounts make.")),
          Map.entry("ingredients", INGREDIENTS),
          Map.entry(
              "steps",
              Map.of(
                  "type",
                  List.of("array", "null"),
                  "maxItems",
                  RecipeFields.ENTRIES_MAX,
                  "description",
                  "How to cook it, a step each, in order, without numbers in front.",
                  "items",
                  Map.of("type", "string", "maxLength", RecipeFields.STEP_MAX))),
          Map.entry(
              "source",
              optionalText(
                  RecipeFields.SOURCE_MAX,
                  "Where it is from: a link, or text such as a book and its page.")),
          Map.entry(
              "note", optionalText(RecipeFields.NOTE_MAX, "The Family's own remarks «Заметка».")),
          Map.entry(
              "makeAhead",
              Map.of(
                  "type",
                  "boolean",
                  "description",
                  "«Заготовка»: worth cooking in advance and keeping for later.")),
          Map.entry(
              "kcal",
              optional(
                  0,
                  RecipeFields.KCAL_MAX,
                  "Your estimate of the kcal per serving; the app shows it with ≈.")),
          Map.entry(
              "protein",
              optional(
                  0,
                  RecipeFields.PROTEIN_MAX,
                  "Your estimate of the protein per serving, in grams; the app shows it with ≈.")));

  private static final Map<String, Object> RECIPE_NAME =
      Map.of("type", "string", "maxLength", RecipeFields.NAME_MAX);

  @Bean
  List<SyncToolSpecification> recipeTools(
      RecipeReads reads, RecipeWrites writes, AssistantUploads uploads) {
    return List.of(
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "list_recipes",
                "Recipes",
                "The Family's recipes «Рецепты», newest first: id, name, favourite, minutes,"
                    + " servings, source, makeAhead, kcal and protein (estimates per serving),"
                    + " hasCover and the url; get_recipe has the ingredients and steps. All of"
                    + " them, or those that fit every argument given: tab saved («Сохранённые»)"
                    + " or favourites («Избранные»), search in the names of recipes and their"
                    + " ingredients, quick («До 30 мин») and makeAhead («Заготовка»).",
                schema(
                    Map.of(
                        "tab",
                        Map.of("type", "string", "enum", List.of("saved", "favourites")),
                        "search",
                        Map.of("type", "string"),
                        "quick",
                        Map.of("type", "boolean", "default", false),
                        "makeAhead",
                        Map.of("type", "boolean", "default", false)))),
            reads::listRecipes),
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "get_recipe",
                "Recipe",
                "One recipe whole: what list_recipes gives, its ingredients (name, amount, unit,"
                    + " remark; the amounts are for all its servings), steps and note. kcal and"
                    + " protein are estimates per serving.",
                schema(Map.of("recipeId", UUID_TEXT), List.of("recipeId"))),
            reads::getRecipe),
        tool(
            define(
                Scopes.FAMILY,
                Effect.APPEND,
                "create_recipe",
                "Create recipe",
                "Adds a recipe for the Family, from a screenshot, a photo of a page, a link or a"
                    + " text. Only the name is required; leave out what the source doesn't say,"
                    + " but for kcal and protein, which you may estimate. It always lands in"
                    + " «Сохранённые». Outside an import (importId) each call"
                    + " adds one: look in list_recipes first.",
                schema(
                    with(
                        RECIPE_FIELDS,
                        Map.of(
                            "name", RECIPE_NAME, "importId", RECIPE_IMPORT_ID, "dryRun", DRY_RUN)),
                    List.of("name"))),
            writes::createRecipe),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "update_recipe",
                "Update recipe",
                "Changes a recipe: only the fields given change, and null clears an optional one."
                    + " ingredients and steps are each replaced as a whole: send every one of"
                    + " them, as get_recipe gives them. favourite: true moves it to «Избранные»,"
                    + " false back to «Сохранённые». Nothing can be deleted. Answers the recipe as"
                    + " get_recipe does.",
                schema(
                    with(
                        RECIPE_FIELDS,
                        Map.of(
                            "recipeId",
                            UUID_TEXT,
                            "name",
                            RECIPE_NAME,
                            "favourite",
                            Map.of("type", "boolean"))),
                    List.of("recipeId"))),
            writes::updateRecipe),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                RecipeWrites.ADD_RECIPE_TO_SHOPPING,
                "Add recipe to shopping",
                "Puts what a recipe needs on a shopping List «Покупки» (listId from list_lists),"
                    + " names only, each in the Category it last had there. Leaves out what is"
                    + " usually at home «Обычно есть дома» and what is open there already, and"
                    + " answers what was added, alreadyOpen, usuallyAtHome and notInRecipe. The"
                    + " List shows the recipe above its items, where the Member can take them back"
                    + " as one, so use this and not add_items for a recipe.",
                schema(
                    Map.of(
                        "recipeId",
                        UUID_TEXT,
                        "listId",
                        UUID_TEXT,
                        "names",
                        Map.of(
                            "type",
                            "array",
                            "minItems",
                            1,
                            "maxItems",
                            RecipeFields.ENTRIES_MAX,
                            "description",
                            "Instead of all that is not usually at home, exactly these names of"
                                + " the recipe's ingredients, as get_recipe gives them; also one"
                                + " usually at home that ran out. Not remembered for next time.",
                            "items",
                            Map.of(
                                "type", "string", "maxLength", RecipeFields.INGREDIENT_NAME_MAX)),
                        "dryRun",
                        Map.of(
                            "type",
                            "boolean",
                            "default",
                            false,
                            "description",
                            "Answer what would be added and left out, writing nothing.")),
                    List.of("recipeId", "listId"))),
            writes::addToShopping),
        tool(
            define(
                Scopes.FAMILY,
                Effect.UPLOAD,
                AssistantUploads.START_COVER_UPLOAD,
                "Start cover upload",
                "Step 1 of uploading a photo (JPEG or PNG, at most 20 MB; the app makes it"
                    + " smaller) as a recipe's cover, in place of any it has. Answers a one-time"
                    + " uploadUrl, valid 10 minutes: step 2 is an HTTP PUT of the file's bytes to"
                    + " it, from a shell on the computer with the file: curl -sS -T <file>"
                    + " <uploadUrl>. The PUT answers the recipe's url. Only where you have a shell"
                    + " and network access to this app (Claude Code, Codex CLI); a plain chat can't"
                    + " upload. Every PUT uses the URL up, even one that fails (too large, another"
                    + " type): call start_cover_upload again for a new URL. A used or expired URL"
                    + " is 410: start again.",
                schema(
                    Map.of(
                        "recipeId",
                        UUID_TEXT,
                        "mimeType",
                        Map.of(
                            "type",
                            "string",
                            "enum",
                            List.copyOf(new TreeSet<>(RecipeCovers.TYPES))),
                        "size",
                        FILE_SIZE,
                        "importId",
                        described(
                            IMPORT_ID_TEXT,
                            "The importId the recipe was created with, when this cover is part of"
                                + " that import: always give it then, or undo_import takes the"
                                + " cover for a later change and keeps the recipe.")),
                    List.of("recipeId", "mimeType", "size"))),
            uploads::startCover));
  }

  /** The undo of an Assistant import, of Recipes and Medical records alike. */
  @Bean
  List<SyncToolSpecification> importTools(ImportUndo undo) {
    return List.of(
        tool(
            define(
                Scopes.FAMILY,
                Effect.DELETE,
                "undo_import",
                "Undo import",
                "Deletes what an import (importId) of yours, through this assistant, added in the"
                    + " last 7 days: recipes with their covers, and on Medical cards illnesses,"
                    + " conditions, doses, temperatures, notes and documents. Keeps, and lists in"
                    + " kept with a reason, what was changed since (changed), is older than 7 days"
                    + " (expired), holds records from outside the import (holds_other_records) or"
                    + " is on a note that stays (on_kept_record). After 7 days it is"
                    + " assistant_import.expired. Without the permission to write"
                    + " Medical cards only recipes are undone, and Medical records are neither"
                    + " undone nor mentioned; if you know of any, tell the Member they stay. The"
                    + " only delete there is: use it only when the Member asks to undo an import.",
                schema(Map.of("importId", IMPORT_ID_TEXT), List.of("importId"))),
            undo::undo));
  }

  @Bean
  List<SyncToolSpecification> medicalTools(MedicalReads medical) {
    return List.of(
        tool(
            define(
                Scopes.MEDICAL,
                Effect.READ,
                "get_medical_history",
                "Medical history",
                "A Medical card «Медкарта»: the Member's own (person \"me\") or a child's. Its"
                    + " illnesses «Болезни» (latest first) and conditions «Диагнозы/наблюдения»"
                    + " (long-running matters such as vision or asthma), each with ended (marked"
                    + " «Завершена») and its events by date (YYYY-MM-DD) and time (HH:mm):"
                    + " medicine_dose (medicine, amount, temperature if measured), temperature,"
                    + " note (title); description and documentId when present. Then the family's"
                    + " medicines «Лекарства». Another adult's card can't be read.",
                schema(Map.of("person", PERSON), List.of("person"))),
            medical::history),
        tool(
            define(
                Scopes.MEDICAL,
                Effect.READ,
                "list_documents",
                "Medical documents",
                "The documents «Документы» on a Medical card (person \"me\" or a child's id),"
                    + " newest first: id, title, date, description, type (pdf, jpeg, png, heic),"
                    + " size in bytes, the event it belongs to with its illness or condition, and"
                    + " the url. Read one with get_document.",
                schema(Map.of("person", PERSON), List.of("person"))),
            medical::documents),
        contentTool(
            define(
                Scopes.MEDICAL,
                Effect.READ,
                "get_document",
                "Medical document",
                "One document's metadata (as list_documents gives it) and its content: a photo as"
                    + " an image; a PDF page by page, a page with text as its text and a scanned"
                    + " page as an image. A call gives the whole text, up to "
                    + DocumentContents.MAX_TEXT
                    + " characters, and at most "
                    + DocumentContents.MAX_PAGES
                    + " scanned pages; truncated: true lists the pages left out in notShown, to"
                    + " ask for with pages (page numbers from 1; default all). pageCount says how"
                    + " many there are. A HEIC photo has no content here.",
                schema(
                    Map.of(
                        "documentId",
                        UUID_TEXT,
                        "pages",
                        Map.of(
                            "type",
                            "array",
                            "items",
                            Map.of("type", "integer", "minimum", 1),
                            "minItems",
                            1)),
                    List.of("documentId"))),
            medical::content));
  }

  private static final Map<String, Object> IMPORT_ID =
      described(
          IMPORT_ID_TEXT,
          "Makes this record part of an Assistant import «Импорт»: give every record of one task"
              + " (an illness's history, a folder of documents) the same importId of your own"
              + " choosing. Its records send no notifications, the 48-hour rule doesn't apply"
              + " (illnessId is required), the log shows the import as one row, and the import"
              + " can be undone whole within 7 days.");

  private static final Map<String, Object> AT =
      Map.of(
          "type",
          "string",
          "description",
          "When, as the Member said it: YYYY-MM-DD, or YYYY-MM-DDTHH:mm with the time (the app's"
              + " day and time, see whoami).");

  private static final Map<String, Object> ILLNESS_ID =
      Map.of(
          "type",
          "string",
          "format",
          "uuid",
          "description",
          "The illness on the same card to add it to (from get_medical_history). Left out, it"
              + " joins the not-ended illness with the latest event if that event was in the last"
              + " 48 hours, as the app does; otherwise a new illness «Болезнь <day>» is started."
              + " Required with importId.");

  @Bean
  List<SyncToolSpecification> medicalWriteTools(MedicalWrites medical, AssistantUploads uploads) {
    return List.of(
        tool(
            define(
                Scopes.MEDICAL_WRITE,
                Effect.UPLOAD,
                "start_upload",
                "Start document upload",
                "Step 1 of uploading a file (PDF, JPEG or PNG, at most 20 MB) as a Document to"
                    + " a Medical card. Answers a one-time uploadUrl, valid 10 minutes: step 2"
                    + " is an HTTP PUT of the file's bytes to it, from a shell on the computer"
                    + " with the file: curl -sS -T <file> <uploadUrl>. The PUT answers"
                    + " documentId (and title, url); pass it to add_note to put it on a note."
                    + " Only where you have a shell and network access to this app (Claude Code,"
                    + " Codex CLI); a plain chat can't upload. Every PUT uses the URL up, even"
                    + " one that fails (too large, another type): call start_upload again for a"
                    + " new URL. A used or expired URL is 410: start again. Give importId to"
                    + " make the Document part of an import.",
                schema(
                    Map.of(
                        "person",
                        PERSON,
                        "fileName",
                        Map.of("type", "string", "maxLength", 255),
                        "mimeType",
                        Map.of(
                            "type",
                            "string",
                            "enum",
                            List.copyOf(new TreeSet<>(DocumentUploads.ASSISTANT_TYPES))),
                        "size",
                        FILE_SIZE,
                        "importId",
                        IMPORT_ID),
                    List.of("person", "fileName", "mimeType", "size"))),
            uploads::start),
        tool(
            define(
                Scopes.MEDICAL_WRITE,
                Effect.APPEND,
                "create_illness",
                "Create illness",
                "Adds an illness «Болезнь» (a bout of being ill: a cold, an otitis) to a Medical"
                    + " card: the Member's own (person \"me\") or a child's. ended: true adds"
                    + " it as over («Завершена»), for a past one. Answers its id for log_dose,"
                    + " log_temperature and add_note.",
                schema(
                    Map.of(
                        "person",
                        PERSON,
                        "name",
                        Map.of("type", "string"),
                        "ended",
                        Map.of("type", "boolean", "default", false),
                        "importId",
                        IMPORT_ID,
                        "dryRun",
                        DRY_RUN),
                    List.of("person", "name"))),
            medical::createIllness),
        tool(
            define(
                Scopes.MEDICAL_WRITE,
                Effect.APPEND,
                "create_condition",
                "Create condition",
                "Adds a condition «Диагноз/наблюдение» (a long-running matter: vision, teeth,"
                    + " asthma) to a Medical card (person \"me\" or a child's id). It holds"
                    + " notes only (add_note), never doses or temperatures.",
                schema(
                    Map.of(
                        "person",
                        PERSON,
                        "name",
                        Map.of("type", "string"),
                        "description",
                        Map.of("type", "string"),
                        "importId",
                        IMPORT_ID,
                        "dryRun",
                        DRY_RUN),
                    List.of("person", "name"))),
            medical::createCondition),
        tool(
            define(
                Scopes.MEDICAL_WRITE,
                Effect.APPEND,
                "log_dose",
                "Log medicine dose",
                "Records that a medicine was given «Приём лекарства»: how much (free text, «5"
                    + " мл»), when, and the temperature then if measured (34.0–43.0). The"
                    + " medicine must be in the family's list «Лекарства» (get_medical_history"
                    + " lists them): medicineId, or medicineName matched ignoring case by"
                    + " containment; none or several matching is medical.medicine_not_found with"
                    + " the list. Medicines are never created here. Only with values the Member"
                    + " said. A dose on a child's card now notifies the other adult.",
                schema(
                    Map.ofEntries(
                        Map.entry("person", PERSON),
                        Map.entry("medicineId", UUID_TEXT),
                        Map.entry("medicineName", Map.of("type", "string")),
                        Map.entry("amount", Map.of("type", "string")),
                        Map.entry("at", AT),
                        Map.entry("temperature", Map.of("type", "number")),
                        Map.entry("illnessId", ILLNESS_ID),
                        Map.entry("importId", IMPORT_ID),
                        Map.entry("dryRun", DRY_RUN)),
                    List.of("person", "amount", "at"))),
            medical::logDose),
        tool(
            define(
                Scopes.MEDICAL_WRITE,
                Effect.APPEND,
                "log_temperature",
                "Log temperature",
                "Records a measured body temperature «Температура» (34.0–43.0 °C, one decimal)"
                    + " on a Medical card, with no medicine given. Only with a value the Member"
                    + " said.",
                schema(
                    Map.of(
                        "person",
                        PERSON,
                        "value",
                        Map.of("type", "number"),
                        "at",
                        AT,
                        "illnessId",
                        ILLNESS_ID,
                        "importId",
                        IMPORT_ID,
                        "dryRun",
                        DRY_RUN),
                    List.of("person", "value", "at"))),
            medical::logTemperature),
        tool(
            define(
                Scopes.MEDICAL_WRITE,
                Effect.APPEND,
                "add_note",
                "Add note",
                "Adds a note «Заметка» («Сходили к доктору», a test result) to an illness or a"
                    + " condition (its id from get_medical_history), dated YYYY-MM-DD with an"
                    + " optional time HH:mm: text is its title, description the details.",
                schema(
                    Map.of(
                        "illnessOrConditionId",
                        UUID_TEXT,
                        "date",
                        Map.of("type", "string", "format", "date"),
                        "time",
                        Map.of("type", "string"),
                        "text",
                        Map.of("type", "string"),
                        "description",
                        Map.of("type", "string"),
                        "documentId",
                        Map.of(
                            "type",
                            "string",
                            "format",
                            "uuid",
                            "description",
                            "A Document to put on the note: the documentId an upload of"
                                + " start_upload answered, on the same card and on no other"
                                + " note. It takes the note's date."),
                        "importId",
                        IMPORT_ID,
                        "dryRun",
                        DRY_RUN),
                    List.of("illnessOrConditionId", "date", "text"))),
            medical::addNoteEvent));
  }

  /**
   * The Links tools (spec #235, ticket #265), on every connection: the Assistant works with
   * «Ссылки» as its Member, the writes through the same push rules as the app's.
   */
  @Bean
  List<SyncToolSpecification> linkTools(LinkReads reads, LinkWrites writes) {
    return List.of(
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "list_folders",
                "Folders",
                "The folders of «Ссылки» (saved web links) the Member sees, their pinned ones"
                    + " first: id, name, visibility (private, shared), pinned, how many links and"
                    + " the url.",
                NO_ARGUMENTS),
            arguments -> reads.listFolders()),
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "get_folder",
                "Folder",
                "One folder with all its links, newest first: id, title, description (what the page"
                    + " or post says beyond its title), note (the family's own words), address,"
                    + " creator, added (date and time) and url. What a link doesn't have is left"
                    + " out. A link saved without a title has its page's, read some seconds later,"
                    + " with the description.",
                schema(Map.of("folderId", UUID_TEXT), List.of("folderId"))),
            reads::getFolder),
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "search_links",
                "Search links",
                "Links whose title, description, note or address, or the post or thread the app keeps"
                    + " of the link (its author or text), contains the text, ignoring case, across"
                    + " all folders the Member sees, newest first, each as get_folder gives it and"
                    + " with its folder. The kept text itself is not given: the link's url opens"
                    + " it.",
                schema(
                    Map.of(
                        "text",
                        Map.of("type", "string"),
                        "limit",
                        Map.of("type", "integer", "minimum", 1, "maximum", 200, "default", 30)),
                    List.of("text"))),
            reads::searchLinks),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "create_folder",
                "Create folder",
                "Creates a folder for links, private by default. If the Member already sees a"
                    + " folder of that name (ignoring case), that folder is returned with"
                    + " existing: true, whatever its visibility, and nothing is created.",
                schema(
                    Map.of(
                        "name",
                        Map.of("type", "string", "maxLength", 100),
                        "visibility",
                        Map.of("type", "string", "enum", List.of("private", "shared"))),
                    List.of("name"))),
            writes::createFolder),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "add_links",
                "Add links",
                "Saves up to 50 links into a folder the Member sees: address (http or https), and"
                    + " optionally a title and a note (why it was saved). An address already in"
                    + " that folder is skipped and reported in skipped, so a retry adds nothing"
                    + " twice. A bad address is link.address_invalid, named in params.address, and"
                    + " then nothing is saved.",
                schema(
                    Map.of(
                        "folderId",
                        UUID_TEXT,
                        "links",
                        Map.of(
                            "type",
                            "array",
                            "minItems",
                            1,
                            "maxItems",
                            LinkWrites.MAX_LINKS,
                            "items",
                            Map.of(
                                "type",
                                "object",
                                "properties",
                                Map.of(
                                    "address",
                                        Map.of(
                                            "type", "string", "maxLength", SavedLink.MAX_ADDRESS),
                                    "title",
                                        Map.of("type", "string", "maxLength", SavedLink.MAX_TITLE),
                                    "note",
                                        Map.of("type", "string", "maxLength", SavedLink.MAX_NOTE)),
                                "required",
                                List.of("address")))),
                    List.of("folderId", "links"))),
            writes::addLinks),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "update_link",
                "Update link",
                "Changes a link: only the fields given change, and null clears a text. The"
                    + " title and description come from the page until someone writes their own;"
                    + " cleared, they show the page's again. description is what the page or post"
                    + " says, note is why the family saved it: keep them apart. A video saved"
                    + " from a phone has no description. Another folderId moves it to that folder;"
                    + " a link another Member saved can't move from a shared folder into a private"
                    + " one (link.creator_only_to_private). Nothing can be deleted.",
                schema(
                    Map.of(
                        "linkId",
                        UUID_TEXT,
                        "title",
                        NULLABLE_TEXT,
                        "description",
                        NULLABLE_TEXT,
                        "note",
                        NULLABLE_TEXT,
                        "folderId",
                        UUID_TEXT),
                    List.of("linkId"))),
            writes::updateLink));
  }

  /**
   * The Lessons tools (spec #330, ticket #340), on every connection: the Assistant reads «Занятия»
   * as its Member and records what happened. A Course itself, its schedule and its Breaks are
   * changed, and Payments corrected or deleted, only in the app.
   */
  @Bean
  List<SyncToolSpecification> lessonTools(LessonReads reads, LessonWrites writes) {
    Map<String, Object> courseId = described(UUID_TEXT, "The course's id from list_courses.");
    Map<String, Object> day = Map.of("type", "string", "format", "date");
    return List.of(
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "list_courses",
                "Courses",
                "The courses of «Занятия» (swimming, English, music…) the Member sees, the"
                    + " children's and their own: id, name, person (kind child, or me for the"
                    + " Member's own), left (paid lessons left; below zero, lessons owed),"
                    + " paymentDue, package (how many lessons are usually paid for at once, and"
                    + " the usual sum; no sum: none is set, not free), nextLessons (as in"
                    + " get_course) and url. finishedCourses are"
                    + " over, with their last day in finished: use one only when the Member means"
                    + " it. Find the course by whose it is and its subject; when several match (two"
                    + " children who swim), ask the Member which one before writing.",
                NO_ARGUMENTS),
            arguments -> reads.listCourses()),
        tool(
            define(
                Scopes.FAMILY,
                Effect.READ,
                "get_course",
                "Course",
                "One course as list_courses gives it, with its history. nextLessons are the"
                    + " nearest three from today on, and every later one cancelled, moved or added;"
                    + " during a break without an end or without a schedule only those moved or"
                    + " added. A lesson has id"
                    + " (for change_lesson), day, cancelled, stillCounts (cancelled, but a paid"
                    + " lesson is used up all the same), movedFrom (its day in the schedule) and"
                    + " added (outside the schedule). history has past lessons and payments, newest"
                    + " first, each with its kind; a payment has day, lessons, sum and currency"
                    + " (left out: what was paid isn't known), recordedBy and via (the Assistant). moreHistory: older ones were left out.",
                schema(
                    Map.of(
                        "courseId",
                        courseId,
                        "historyLimit",
                        Map.of("type", "integer", "minimum", 1, "maximum", 500, "default", 30)),
                    List.of("courseId"))),
            reads::getCourse),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "record_payment",
                "Record payment",
                "Records that lessons of a course were paid for, only when the Member says so."
                    + " Without lessons it is the usual package with its usual sum; give the"
                    + " number and the sum when the Member names others. The same payment (day,"
                    + " number and sum) already there, from the app too, is returned with"
                    + " existing: true and nothing is written, so a retry is safe. Answers the"
                    + " payment and the course with its new count. A payment can be corrected or"
                    + " deleted only in the app.",
                schema(
                    Map.of(
                        "courseId",
                        courseId,
                        "lessons",
                        Map.of(
                            "type",
                            "integer",
                            "minimum",
                            1,
                            "maximum",
                            CourseOverview.MOST_LESSONS,
                            "description",
                            "How many lessons were paid for; left out, the usual package."),
                        "sum",
                        Map.of(
                            "type",
                            List.of("number", "null"),
                            "description",
                            "What was paid, up to 1000000 with two decimals; null: not known. Left"
                                + " out, the usual sum for the usual number of lessons, none for"
                                + " another number."),
                        "currency",
                        Map.of(
                            "type",
                            "string",
                            "enum",
                            Arrays.stream(Currency.values()).map(Currency::name).toList(),
                            "description",
                            "Of the sum, given with it; left out, the package's."),
                        "day",
                        described(day, "The day it was paid, up to a year ago; today by default.")),
                    List.of("courseId"))),
            writes::recordPayment),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "change_lesson",
                "Change lesson",
                "Changes one lesson, a next or a past one, by its id from get_course. cancel: it"
                    + " doesn't take place, and the paid lesson is kept, unless stillCounts is true"
                    + " (the teacher charges for it: ask if unclear). move: it takes place on"
                    + " another day, and is no longer cancelled. restore: undoes a cancellation and"
                    + " a move, so it is on its day in the schedule again; an added lesson stays on"
                    + " its day, and so does a moved one whose day in the schedule has no lesson any"
                    + " more (a break, a new schedule); such a one, moved again to a"
                    + " day of that break or schedule, becomes an added lesson with a new id;"
                    + " otherwise the id stays the same. What the"
                    + " lesson already is writes nothing. An added lesson can be deleted only in the app: cancel it. For several"
                    + " weeks without lessons the app has a break «Перерыв». Answers the course.",
                schema(
                    Map.of(
                        "courseId",
                        courseId,
                        "lessonId",
                        described(UUID_TEXT, "The lesson's id from nextLessons or history."),
                        "action",
                        Map.of("type", "string", "enum", List.of("cancel", "move", "restore")),
                        "day",
                        described(
                            day,
                            "Only with move: the new day, from the course's first day to a year"
                                + " ahead."),
                        "stillCounts",
                        Map.of(
                            "type",
                            "boolean",
                            "default",
                            false,
                            "description",
                            "Only with cancel: the paid lesson is used up all the same.")),
                    List.of("courseId", "lessonId", "action"))),
            writes::changeLesson),
        tool(
            define(
                Scopes.FAMILY,
                Effect.WRITE,
                "add_lesson",
                "Add lesson",
                "Adds one lesson outside the course's schedule, past or to come; it uses up a paid"
                    + " one. Not to a finished course: it is resumed only in the app. To put a"
                    + " lesson on another day, use change_lesson with move instead."
                    + " One already added on that day is returned with existing: true and nothing is"
                    + " written. Answers the lesson and the course.",
                schema(
                    Map.of(
                        "courseId",
                        courseId,
                        "day",
                        described(day, "From the course's first day to a year ahead.")),
                    List.of("courseId", "day"))),
            writes::addLesson));
  }

  /** An object schema with these optional properties. */
  private static McpSchema.JsonSchema schema(Map<String, Object> properties) {
    return schema(properties, List.of());
  }

  private static McpSchema.JsonSchema schema(
      Map<String, Object> properties, List<String> required) {
    return new McpSchema.JsonSchema("object", properties, required, false, null, null);
  }

  private static Map<String, Object> with(Map<String, Object> some, Map<String, Object> more) {
    Map<String, Object> all = new LinkedHashMap<>(some);
    all.putAll(more);
    return all;
  }

  /** A whole number in this range, or null: none. */
  private static Map<String, Object> optional(int minimum, int maximum, String description) {
    return Map.of(
        "type",
        List.of("integer", "null"),
        "minimum",
        minimum,
        "maximum",
        maximum,
        "description",
        description);
  }

  /** Text of at most so many characters, or null: none. */
  private static Map<String, Object> optionalText(int maxLength, String description) {
    return Map.of(
        "type", List.of("string", "null"), "maxLength", maxLength, "description", description);
  }

  /** A property's schema with a description added. */
  private static Map<String, Object> described(Map<String, Object> schema, String description) {
    Map<String, Object> described = new LinkedHashMap<>(schema);
    described.put("description", description);
    return Map.copyOf(described);
  }

  /**
   * What a tool does to the Member's data, as its MCP annotations tell the Assistant: read-only,
   * destructive, idempotent, open-world.
   */
  private enum Effect {
    /** Changes nothing, so a retry is safe. */
    READ(true, false, true, false),
    /**
     * Adds or changes, never deletes, and a retry with the same arguments writes nothing twice
     * (spec #167 "Idempotency").
     */
    WRITE(false, false, true, false),
    /**
     * Adds a record each call (a Medical write): it deletes nothing, but a retry adds another, so
     * it is not idempotent.
     */
    APPEND(false, false, false, false),
    /** Hands out a one-time upload URL that a shell then reaches outside the MCP call. */
    UPLOAD(false, false, false, true),
    /** Deletes (the import's records), and a retry deletes nothing more. */
    DELETE(false, true, true, false);

    private final boolean readOnly;
    private final boolean destructive;
    private final boolean idempotent;
    private final boolean openWorld;

    Effect(boolean readOnly, boolean destructive, boolean idempotent, boolean openWorld) {
      this.readOnly = readOnly;
      this.destructive = destructive;
      this.idempotent = idempotent;
      this.openWorld = openWorld;
    }
  }

  /**
   * A tool's definition: the scope a token needs to see and call it ({@link ToolScopes}), what it
   * does, and what the Assistant reads of it.
   */
  private static McpSchema.Tool define(
      String scope,
      Effect effect,
      String name,
      String title,
      String description,
      McpSchema.JsonSchema input) {
    return McpSchema.Tool.builder()
        .name(name)
        .title(title)
        .description(description)
        .inputSchema(input)
        .annotations(
            new McpSchema.ToolAnnotations(
                title,
                effect.readOnly,
                effect.destructive,
                effect.idempotent,
                effect.openWorld,
                null))
        .meta(ToolScopes.meta(scope))
        .build();
  }

  /** A tool whose result is its answer as JSON text. */
  private SyncToolSpecification tool(McpSchema.Tool tool, Function<ToolArguments, Object> answer) {
    return contentTool(tool, arguments -> List.of(text.of(answer.apply(arguments))));
  }

  /** A tool whose result is these contents, such as a Document's JSON and its pages. */
  private SyncToolSpecification contentTool(
      McpSchema.Tool tool, Function<ToolArguments, List<McpSchema.Content>> contents) {
    return SyncToolSpecification.builder()
        .tool(tool)
        .callHandler(
            (context, request) ->
                result(contents, new ToolArguments(request.arguments(), NullArguments.current())))
        .build();
  }

  private McpSchema.CallToolResult result(
      Function<ToolArguments, List<McpSchema.Content>> contents, ToolArguments arguments) {
    try {
      return McpSchema.CallToolResult.builder().content(contents.apply(arguments)).build();
    } catch (ApiException e) {
      return errors.result(e.error().code(), e.error().params());
    }
  }
}
