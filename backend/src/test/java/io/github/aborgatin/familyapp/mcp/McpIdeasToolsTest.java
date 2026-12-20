package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FakePushGateway;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.PushDevices;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.modelcontextprotocol.client.McpSyncClient;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The Ideas tools (spec #189 "MCP tools", ticket #197) called through the MCP Java SDK's client as
 * the connected Member: {@code add_idea}, {@code list_ideas}, {@code get_idea}, {@code
 * comment_idea} and {@code set_idea_status}. The writes go through the sync push, so every push
 * rule applies, and each records an Assistant action; the reads record none.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, FakePushGateway.Config.class})
class McpIdeasToolsTest {

  private static final String ACTIONS = "/api/assistants/actions";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired FakePushGateway gateway;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  String annaId;
  String borisId;
  McpClients clients;

  @BeforeEach
  void annaAndBoris() throws Exception {
    clients = new McpClients(mvc, port);
    FreshInstallation.reset(jdbc);
    gateway.reset();
    clock.set(Instant.parse("2026-12-20T09:30:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    annaId = SyncRequests.memberId(anna);
    borisId = SyncRequests.memberId(boris);
  }

  @AfterEach
  void closeClients() {
    clients.close();
  }

  @Test
  void addIdeaSuggestsAnIdeaAsTheMemberThroughTheAssistant() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);

    String answer =
        call(
            claude,
            "add_idea",
            Map.of("title", " Подарки ко дням рождения ", "details", "Чтобы не забыть"));

    UUID id = UUID.fromString(JsonPath.read(answer, "$.id"));
    assertThat(JsonPath.<String>read(answer, "$.title")).isEqualTo("Подарки ко дням рождения");
    assertThat(JsonPath.<String>read(answer, "$.status")).isEqualTo("new");
    assertThat(JsonPath.<String>read(answer, "$.url")).endsWith("/ideas/" + id);
    assertThat(SyncRequests.fields(boris, "idea", id))
        .containsEntry("authorId", annaId)
        .containsEntry("title", "Подарки ко дням рождения")
        .containsEntry("details", "Чтобы не забыть")
        .containsEntry("status", "new")
        .containsEntry("via", "Claude");
    assertThat(summaries(anna)).containsExactly("Добавил идею «Подарки ко дням рождения»");
  }

  @Test
  void addIdeaKeepsThePushRules() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);

    assertThat(code(claude, "add_idea", Map.of("title", "  "))).isEqualTo("idea.title_blank");
    assertThat(code(claude, "add_idea", Map.of("title", "П".repeat(121))))
        .isEqualTo("idea.too_long");

    assertThat(SyncRequests.changes(anna, "idea")).isEmpty();
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void listIdeasGivesTheOpenOnesNewestActivityFirstAndRecordsNoAction() throws Exception {
    UUID gifts = annasIdea("Подарки");
    clock.set(clock.instant().plus(Duration.ofHours(1)));
    UUID recipes = borisIdea("Рецепты");
    clock.set(clock.instant().plus(Duration.ofHours(1)));
    UUID done = annasIdea("Тёмная тема");
    move(done, "done");
    UUID declined = annasIdea("Игры");
    SyncRequests.pushApplied(boris, comment(declined, "Не для семьи", false, true));
    clock.set(clock.instant().plus(Duration.ofHours(1)));
    SyncRequests.pushApplied(boris, comment(gifts, "Кому?", true, false));
    McpSyncClient claude = clients.assistantOf(anna);

    String open = call(claude, "list_ideas", Map.of());

    assertThat(JsonPath.<List<String>>read(open, "$.ideas[*].title"))
        .containsExactly("Подарки", "Рецепты");
    assertThat(JsonPath.<String>read(open, "$.ideas[0].id")).isEqualTo(gifts.toString());
    assertThat(JsonPath.<String>read(open, "$.ideas[0].author.name")).isEqualTo("Анна");
    assertThat(JsonPath.<String>read(open, "$.ideas[0].status")).isEqualTo("new");
    assertThat(JsonPath.<Boolean>read(open, "$.ideas[0].awaitingAnswer")).isTrue();
    assertThat(JsonPath.<Boolean>read(open, "$.ideas[1].awaitingAnswer")).isFalse();
    assertThat(JsonPath.<String>read(open, "$.ideas[1].author.id")).isEqualTo(borisId);
    assertThat(JsonPath.<String>read(open, "$.ideas[1].url")).endsWith("/ideas/" + recipes);
    assertThat(JsonPath.<Map<String, Object>>read(open, "$.ideas[0].lastActivity"))
        .isEqualTo(local(clock.instant()));

    assertThat(
            JsonPath.<List<String>>read(
                call(claude, "list_ideas", Map.of("status", "declined")), "$.ideas[*].title"))
        .containsExactly("Игры");
    assertThat(
            JsonPath.<List<String>>read(
                call(claude, "list_ideas", Map.of("status", "done")), "$.ideas[*].title"))
        .containsExactly("Тёмная тема");
    assertThat(code(claude, "list_ideas", Map.of("status", "later")))
        .isEqualTo("validation.failed");
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void getIdeaGivesTheIdeaWithItsWholeDiscussionInOrderAndRecordsNoAction() throws Exception {
    UUID gifts = annasIdea("Подарки");
    SyncRequests.pushApplied(boris, comment(gifts, "Кому подарки?", true, false));
    clock.set(clock.instant().plus(Duration.ofMinutes(5)));
    SyncRequests.pushApplied(anna, comment(gifts, "Детям", false, false));
    McpSyncClient claude = clients.assistantOf(boris);

    String idea = call(claude, "get_idea", Map.of("id", gifts.toString()));

    assertThat(JsonPath.<String>read(idea, "$.title")).isEqualTo("Подарки");
    assertThat(JsonPath.<String>read(idea, "$.details")).isEqualTo("Список идей");
    assertThat(JsonPath.<String>read(idea, "$.author.name")).isEqualTo("Анна");
    assertThat(JsonPath.<Map<String, Object>>read(idea, "$.created")).isEqualTo(local(START));
    assertThat(JsonPath.<String>read(idea, "$.status")).isEqualTo("new");
    assertThat(JsonPath.<Object>read(idea, "$.issueUrl")).isNull();
    assertThat(JsonPath.<Boolean>read(idea, "$.awaitingAnswer")).isFalse();
    assertThat(JsonPath.<List<String>>read(idea, "$.discussion[*].writer.name"))
        .containsExactly("Борис", "Анна");
    assertThat(JsonPath.<List<String>>read(idea, "$.discussion[*].text"))
        .containsExactly("Кому подарки?", "Детям");
    assertThat(JsonPath.<List<Boolean>>read(idea, "$.discussion[*].question"))
        .containsExactly(true, false);
    assertThat(JsonPath.<List<Object>>read(idea, "$.discussion[*].via"))
        .containsExactly(null, null);
    Map<String, Object> answered = local(START.plus(Duration.ofMinutes(5)));
    assertThat(JsonPath.<String>read(idea, "$.discussion[1].date")).isEqualTo(answered.get("date"));
    assertThat(JsonPath.<String>read(idea, "$.discussion[1].time")).isEqualTo(answered.get("time"));
    assertThat(summaries(boris)).isEmpty();
  }

  @Test
  void anIdeaThatIsNotThereIsNotFound() throws Exception {
    UUID deleted = annasIdea("Подарки");
    SyncRequests.pushApplied(anna, SyncRequests.delete("idea", deleted));
    McpSyncClient claude = clients.assistantOf(anna);

    for (UUID id : List.of(deleted, UUID.randomUUID())) {
      String refused = error(claude, "get_idea", Map.of("id", id.toString()));
      assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("idea.not_found");
      assertThat(JsonPath.<String>read(refused, "$.message"))
          .isEqualTo("Такой идеи нет: возможно, её удалили. Возьмите id из list_ideas.");
      assertThat(code(claude, "comment_idea", Map.of("id", id.toString(), "text", "Как дела?")))
          .isEqualTo("idea.not_found");
      assertThat(
              code(claude, "set_idea_status", Map.of("id", id.toString(), "status", "discussing")))
          .isEqualTo("idea.not_found");
    }
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void commentIdeaWritesAsTheMemberThroughTheAssistant() throws Exception {
    UUID gifts = annasIdea("Подарки");
    McpSyncClient claude = clients.assistantOf(boris);

    call(claude, "comment_idea", Map.of("id", gifts.toString(), "text", " Хорошая идея "));
    clock.set(clock.instant().plus(Duration.ofMinutes(1)));
    String idea =
        call(
            claude,
            "comment_idea",
            Map.of("id", gifts.toString(), "text", "Кому подарки?", "ask_author", true));

    assertThat(JsonPath.<List<String>>read(idea, "$.discussion[*].text"))
        .containsExactly("Хорошая идея", "Кому подарки?");
    assertThat(JsonPath.<List<String>>read(idea, "$.discussion[*].via"))
        .containsExactly("Claude", "Claude");
    assertThat(JsonPath.<Boolean>read(idea, "$.awaitingAnswer")).isTrue();
    assertThat(SyncRequests.changes(anna, "idea_comment"))
        .extracting(change -> change.get("fields"))
        .allSatisfy(
            fields ->
                assertThat(fields)
                    .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                    .containsEntry("authorId", borisId)
                    .containsEntry("via", "Claude"));
    assertThat(summaries(boris))
        .containsExactly("Спросил автора идеи «Подарки»", "Написал в идею «Подарки»");
  }

  @Test
  void theAuthorsAssistantCannotAskTheAuthor() throws Exception {
    UUID gifts = annasIdea("Подарки");
    McpSyncClient claude = clients.assistantOf(anna);

    String refused =
        error(
            claude,
            "comment_idea",
            Map.of("id", gifts.toString(), "text", "Кому подарки?", "ask_author", true));

    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("idea.question_from_author");
    assertThat(JsonPath.<String>read(refused, "$.message"))
        .isEqualTo(
            "Это ваша идея: вопрос к автору задать себе нельзя. Напишите обычный комментарий,"
                + " без ask_author.");
    assertThat(SyncRequests.changes(anna, "idea_comment")).isEmpty();
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void setIdeaStatusMovesItAndSetsItsIssueLink() throws Exception {
    UUID gifts = annasIdea("Подарки");
    McpSyncClient claude = clients.assistantOf(boris);
    String issue = "https://github.com/example/family/issues/123";

    call(claude, "set_idea_status", Map.of("id", gifts.toString(), "status", "discussing"));
    clock.set(clock.instant().plus(Duration.ofMinutes(1)));
    call(claude, "set_idea_status", Map.of("id", gifts.toString(), "issue_url", issue));
    clock.set(clock.instant().plus(Duration.ofMinutes(1)));
    String idea =
        call(
            claude,
            "set_idea_status",
            Map.of("id", gifts.toString(), "status", "in_progress", "issue_url", issue + "0"));

    assertThat(JsonPath.<String>read(idea, "$.status")).isEqualTo("in_progress");
    assertThat(JsonPath.<String>read(idea, "$.issueUrl")).isEqualTo(issue + "0");
    assertThat(SyncRequests.fields(anna, "idea", gifts))
        .containsEntry("status", "in_progress")
        .containsEntry("issueUrl", issue + "0");
    assertThat(summaries(boris))
        .containsExactly(
            "Перевёл идею «Подарки» в «В работе», добавил ссылку на issue",
            "Добавил ссылку на issue к идее «Подарки»",
            "Перевёл идею «Подарки» в «Обсуждаем»");
  }

  @Test
  void whatTheIdeaAlreadyHasWritesAndLogsNothing() throws Exception {
    UUID gifts = annasIdea("Подарки");
    McpSyncClient claude = clients.assistantOf(boris);
    String issue = "https://github.com/example/family/issues/123";
    call(
        claude,
        "set_idea_status",
        Map.of("id", gifts.toString(), "status", "discussing", "issue_url", issue));
    long version = SyncRequests.version(SyncRequests.pull(anna, 0));

    call(
        claude,
        "set_idea_status",
        Map.of("id", gifts.toString(), "status", "discussing", "issue_url", issue));

    assertThat(SyncRequests.version(SyncRequests.pull(anna, 0))).isEqualTo(version);
    assertThat(summaries(boris)).hasSize(1);
  }

  @Test
  void declinedTakesAReasonWrittenAsTheCommentThatDeclines() throws Exception {
    UUID gifts = annasIdea("Подарки");
    McpSyncClient claude = clients.assistantOf(boris);

    String idea =
        call(
            claude,
            "set_idea_status",
            Map.of("id", gifts.toString(), "status", "declined", "reason", "Уже есть в списках"));

    assertThat(JsonPath.<String>read(idea, "$.status")).isEqualTo("declined");
    assertThat(JsonPath.<List<String>>read(idea, "$.discussion[*].text"))
        .containsExactly("Уже есть в списках");
    assertThat(JsonPath.<List<Boolean>>read(idea, "$.discussion[*].declines"))
        .containsExactly(true);
    assertThat(summaries(boris)).containsExactly("Отказался от идеи «Подарки»");

    call(
        claude,
        "set_idea_status",
        Map.of("id", gifts.toString(), "status", "declined", "reason", "Уже есть в списках"));
    assertThat(SyncRequests.changes(anna, "idea_comment")).hasSize(1);
    assertThat(summaries(boris)).hasSize(1);
  }

  @Test
  void aReasonGoesExactlyWithDeclinedAndAStatusOrIssueLinkIsNeeded() throws Exception {
    UUID gifts = annasIdea("Подарки");
    McpSyncClient claude = clients.assistantOf(boris);
    String id = gifts.toString();

    assertThat(field(claude, Map.of("id", id, "status", "declined"))).isEqualTo("reason required");
    assertThat(field(claude, Map.of("id", id, "status", "done", "reason", "Сделали")))
        .isEqualTo("reason value.invalid");
    assertThat(
            field(
                claude,
                Map.of("id", id, "issue_url", "https://example.com/1", "reason", "Не нужно")))
        .isEqualTo("reason value.invalid");
    assertThat(field(claude, Map.of("id", id))).isEqualTo("status required");
    assertThat(field(claude, Map.of("id", id, "issue_url", "http://example.com/issues/1")))
        .isEqualTo("issueUrl value.invalid");
    assertThat(field(claude, Map.of("id", id, "issue_url", "github.com/example/issues/1")))
        .isEqualTo("issueUrl value.invalid");

    assertThat(SyncRequests.fields(anna, "idea", gifts))
        .containsEntry("status", "new")
        .containsEntry("issueUrl", null);
    assertThat(SyncRequests.changes(anna, "idea_comment")).isEmpty();
    assertThat(summaries(boris)).isEmpty();
  }

  @Test
  void everyIdeaPushOfWhatAnAssistantDidSaysThroughIt() throws Exception {
    PushDevices.switchNotifications(anna, true);
    PushDevices.subscribe(anna, ANNA_PHONE).andExpect(status().isNoContent());
    anna.patchJson("/api/members/me", "{\"developer\":true}").andExpect(status().isOk());
    UUID gifts = annasIdea("Подарки");
    McpSyncClient claude = clients.assistantOf(boris);

    String added = call(claude, "add_idea", Map.of("title", "Рецепты"));
    call(
        claude,
        "comment_idea",
        Map.of("id", gifts.toString(), "text", "Кому подарки?", "ask_author", true));
    call(claude, "set_idea_status", Map.of("id", gifts.toString(), "status", "discussing"));
    call(
        claude,
        "set_idea_status",
        Map.of("id", gifts.toString(), "status", "declined", "reason", "Уже есть"));

    String newUrl = "/ideas/" + JsonPath.read(added, "$.id");
    String giftsUrl = "/ideas/" + gifts;
    for (String[] push :
        List.of(
            new String[] {"new", newUrl},
            new String[] {"question", giftsUrl},
            new String[] {"status", giftsUrl},
            new String[] {"decline", giftsUrl})) {
      FakePushGateway.Push sent =
          gateway.awaitPush(
              candidate ->
                  candidate.payloadJson().path("event").asText().equals(push[0])
                      && candidate.payloadJson().path("url").asText().equals(push[1]));
      assertThat(sent.endpoint()).isEqualTo(ANNA_PHONE);
      assertThat(sent.payloadJson().path("actorName").asText()).isEqualTo("Борис");
      assertThat(sent.payloadJson().path("via").asText()).as(push[0]).isEqualTo("Claude");
    }
  }

  @Test
  void aCommentPushToTheOtherParticipantsSaysThroughTheAssistant() throws Exception {
    PushDevices.switchNotifications(boris, true);
    PushDevices.subscribe(boris, BORIS_PHONE).andExpect(status().isNoContent());
    UUID gifts = annasIdea("Подарки");
    SyncRequests.pushApplied(boris, comment(gifts, "Хорошая идея", false, false));
    McpSyncClient claude = clients.assistantOf(anna);

    call(claude, "comment_idea", Map.of("id", gifts.toString(), "text", "Детям"));

    FakePushGateway.Push sent =
        gateway.awaitPush(
            candidate -> candidate.payloadJson().path("text").asText().equals("Детям"));
    assertThat(sent.endpoint()).isEqualTo(BORIS_PHONE);
    assertThat(sent.payloadJson().path("event").asText()).isEqualTo("comment");
    assertThat(sent.payloadJson().path("actorName").asText()).isEqualTo("Анна");
    assertThat(sent.payloadJson().path("via").asText()).isEqualTo("Claude");
  }

  private static final String ANNA_PHONE = "https://web.push.apple.com/anna-phone";

  private static final String BORIS_PHONE = "https://web.push.apple.com/boris-phone";

  private static final Instant START = Instant.parse("2026-12-20T09:30:00Z");

  /** An Idea of Anna's, from her phone, with details «Список идей»; its id. */
  private UUID annasIdea(String title) throws Exception {
    return idea(anna, annaId, title);
  }

  /** An Idea of Boris's, from his phone; its id. */
  private UUID borisIdea(String title) throws Exception {
    return idea(boris, borisId, title);
  }

  private static UUID idea(Browser device, String authorId, String title) throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(
        device,
        SyncRequests.upsert(
            "idea",
            id,
            "{\"authorId\":\"%s\",\"title\":\"%s\",\"details\":\"Список идей\",\"status\":\"new\"}"
                .formatted(authorId, title)));
    return id;
  }

  private void move(UUID idea, String status) throws Exception {
    SyncRequests.pushApplied(
        boris, SyncRequests.upsert("idea", idea, "{\"status\":\"%s\"}".formatted(status)));
  }

  private static String comment(UUID idea, String text, boolean asksAuthor, boolean declines) {
    return SyncRequests.upsert(
        "idea_comment",
        UUID.randomUUID(),
        "{\"ideaId\":\"%s\",\"text\":\"%s\",\"asksAuthor\":%s,\"declines\":%s}"
            .formatted(idea, text, asksAuthor, declines));
  }

  /**
   * The moment as the read tools give it (as {@code get_list}'s Done): the day and the {@code
   * HH:mm} in the installation's time zone.
   */
  private static Map<String, Object> local(Instant at) {
    java.time.LocalDateTime local =
        java.time.LocalDateTime.ofInstant(at, java.time.ZoneId.systemDefault());
    return Map.of(
        "date",
        local.toLocalDate().toString(),
        "time",
        "%02d:%02d".formatted(local.getHour(), local.getMinute()));
  }

  /** The error code of the tool's call, which must be an error. */
  private static String code(McpSyncClient client, String tool, Map<String, Object> arguments) {
    return JsonPath.read(error(client, tool, arguments), "$.code");
  }

  /** {@code set_idea_status}'s {@code validation.failed}: its one field and code. */
  private static String field(McpSyncClient client, Map<String, Object> arguments) {
    String refused = error(client, "set_idea_status", arguments);
    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("validation.failed");
    return JsonPath.<String>read(refused, "$.params.errors[0].field")
        + " "
        + JsonPath.<String>read(refused, "$.params.errors[0].code");
  }

  /** The Member's Assistant actions log, newest first: each row's summary. */
  private static List<String> summaries(Browser member) throws Exception {
    String page =
        member
            .get(ACTIONS)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(page, "$.actions[*].summary");
  }
}
