package io.github.aborgatin.familyapp.notifications;

import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FakePushGateway;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.PushDevices;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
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
 * Idea Notifications (spec #189 "Notifications", ticket #196): a new Idea goes to each Member with
 * the Developer switch on, a comment to everyone taking part in the Discussion, a Question to the
 * author and a decline to the author as one push each, a status change to the author; at once,
 * never to the Member who acted. Members act through the sync push; pushes are observed on the fake
 * gateway. Anna, Boris and Vera have the Notifications switch on and a phone each; the Developer
 * switch is off for all until a test turns it on. Idea pushes go out one at a time in the order the
 * changes were made, so {@link #sentBefore()} moves Anna's marker Idea last and waits for its push
 * to her: every push before it has then been sent.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, FakePushGateway.Config.class})
class IdeaNotificationsTest {

  static final String ANNA_PHONE = "https://web.push.apple.com/anna-phone";
  static final String BORIS_PHONE = "https://web.push.apple.com/boris-phone";
  static final String VERA_PHONE = "https://web.push.apple.com/vera-phone";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakePushGateway gateway;
  @Autowired TestClock clock;

  Browser anna;
  Browser boris;
  Browser vera;
  String annaId;
  String borisId;
  String veraId;
  final UUID gifts = UUID.randomUUID();
  final UUID marker = UUID.randomUUID();
  int markerMoves;

  @BeforeEach
  void annaBorisAndVeraWithAnnasIdea() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.set(Instant.parse("2026-12-10T09:30:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    FreshInstallation.addMember(jdbc, "vera@example.com", "vera-pass", "Вера", "FEMININE");
    vera = new Browser(mvc);
    vera.openApp();
    vera.postJson("/api/auth/login", "{\"email\":\"vera@example.com\",\"password\":\"vera-pass\"}")
        .andExpect(status().isOk());
    annaId = SyncRequests.memberId(anna);
    borisId = SyncRequests.memberId(boris);
    veraId = SyncRequests.memberId(vera);
    for (Browser device : new Browser[] {anna, boris, vera}) {
      PushDevices.switchNotifications(device, true);
    }
    PushDevices.subscribe(anna, ANNA_PHONE).andExpect(status().isNoContent());
    PushDevices.subscribe(boris, BORIS_PHONE).andExpect(status().isNoContent());
    PushDevices.subscribe(vera, VERA_PHONE).andExpect(status().isNoContent());
    pushApplied(anna, idea(gifts, annaId, "Подарки"), idea(marker, annaId, "Маркер"));
    gateway.reset();
  }

  @Test
  void aNewIdeaIsPushedToEachDeveloperButItsAuthor() throws Exception {
    developer(anna, true);
    developer(boris, true);
    UUID id = UUID.randomUUID();

    pushApplied(anna, idea(id, annaId, "Список подарков"));

    List<FakePushGateway.Push> sent = sentBefore();
    assertThat(sent).extracting(FakePushGateway.Push::endpoint).containsExactly(BORIS_PHONE);
    assertThat(sent.get(0).payloadJson())
        .isEqualTo(
            FakePushGateway.json(
                """
                {"type":"idea","event":"new","actorName":"Анна",\
                "actorGrammaticalGender":"FEMININE","ideaTitle":"Список подарков",\
                "url":"/ideas/%s"}"""
                    .formatted(id)));
    assertThat(sent.get(0).ttl()).isEqualTo(Duration.ofHours(24));
    assertThat(sent.get(0).urgency()).isEqualTo(Urgency.NORMAL);
  }

  @Test
  void aNewIdeaReachesNoOneWithTheDeveloperSwitchOff() throws Exception {
    pushApplied(boris, idea(UUID.randomUUID(), borisId, "Тёмная тема"));

    assertThat(sentBefore()).isEmpty();
  }

  @Test
  void aDeveloperWithTheNotificationsSwitchOffHearsNothing() throws Exception {
    developer(vera, true);
    PushDevices.switchNotifications(vera, false);

    pushApplied(boris, idea(UUID.randomUUID(), borisId, "Тёмная тема"));

    assertThat(sentBefore()).isEmpty();
  }

  @Test
  void editingANewIdeaPushesNothingMore() throws Exception {
    developer(boris, true);

    pushApplied(anna, SyncRequests.upsert("idea", gifts, "{\"title\":\"Подарки к праздникам\"}"));

    assertThat(sentBefore()).isEmpty();
  }

  @Test
  void aStatusChangeIsPushedToTheAuthorWithTheTitle() throws Exception {
    pushApplied(boris, move(gifts, "in_progress"));

    List<FakePushGateway.Push> sent = sentBefore();
    assertThat(sent).extracting(FakePushGateway.Push::endpoint).containsExactly(ANNA_PHONE);
    assertThat(sent.get(0).payloadJson())
        .isEqualTo(
            FakePushGateway.json(
                """
                {"type":"idea","event":"status","actorName":"Борис",\
                "actorGrammaticalGender":"MASCULINE","ideaTitle":"Подарки",\
                "status":"in_progress","url":"/ideas/%s"}"""
                    .formatted(gifts)));
  }

  @Test
  void theAuthorsOwnStatusChangeNotifiesNobody() throws Exception {
    pushApplied(vera, comment(gifts, "Хорошая идея"));
    sentBefore();
    gateway.reset();

    pushApplied(anna, move(gifts, "discussing"));

    assertThat(sentBefore()).isEmpty();
  }

  @Test
  void theSameStatusAgainIsNoChange() throws Exception {
    pushApplied(boris, move(gifts, "new"));

    assertThat(sentBefore()).isEmpty();
  }

  @Test
  void aCommentIsPushedToEveryParticipantButTheWriter() throws Exception {
    pushApplied(vera, comment(gifts, "Хорошая идея"));
    sentBefore();
    gateway.reset();

    pushApplied(boris, comment(gifts, "Давай обсудим"));

    List<FakePushGateway.Push> sent = sentBefore();
    assertThat(sent)
        .extracting(FakePushGateway.Push::endpoint)
        .containsExactlyInAnyOrder(ANNA_PHONE, VERA_PHONE);
    for (FakePushGateway.Push push : sent) {
      assertThat(push.payloadJson())
          .isEqualTo(
              FakePushGateway.json(
                  """
                  {"type":"idea","event":"comment","actorName":"Борис",\
                  "actorGrammaticalGender":"MASCULINE","ideaTitle":"Подарки",\
                  "text":"Давай обсудим","url":"/ideas/%s"}"""
                      .formatted(gifts)));
    }
  }

  @Test
  void theFirstCommentReachesTheAuthorAloneAndTheirOwnReachesTheOthers() throws Exception {
    pushApplied(vera, comment(gifts, "Хорошая идея"));
    List<FakePushGateway.Push> first = sentBefore();
    gateway.reset();
    pushApplied(anna, comment(gifts, "Спасибо"));

    assertThat(first).extracting(FakePushGateway.Push::endpoint).containsExactly(ANNA_PHONE);
    assertThat(first.get(0).payloadJson().get("actorGrammaticalGender").asText())
        .isEqualTo("FEMININE");
    assertThat(sentBefore()).extracting(FakePushGateway.Push::endpoint).containsExactly(VERA_PHONE);
  }

  @Test
  void aLongCommentIsCutAt120Characters() throws Exception {
    String text = "д".repeat(119) + "😀" + "конец";

    pushApplied(boris, comment(gifts, text));

    assertThat(sentBefore().get(0).payloadJson().get("text").asText())
        .isEqualTo("д".repeat(119) + "😀…");
  }

  @Test
  void a120CharacterCommentIsNotCut() throws Exception {
    String text = "д".repeat(120);

    pushApplied(boris, comment(gifts, text));

    assertThat(sentBefore().get(0).payloadJson().get("text").asText()).isEqualTo(text);
  }

  @Test
  void aQuestionReachesTheAuthorAsOneQuestionAndTheOthersAsAComment() throws Exception {
    pushApplied(vera, comment(gifts, "Хорошая идея"));
    sentBefore();
    gateway.reset();

    pushApplied(boris, comment(gifts, "Кому подарки?", true, false));

    List<FakePushGateway.Push> sent = sentBefore();
    assertThat(sent)
        .extracting(FakePushGateway.Push::endpoint)
        .containsExactlyInAnyOrder(ANNA_PHONE, VERA_PHONE);
    assertThat(eventTo(sent, ANNA_PHONE)).isEqualTo("question");
    assertThat(eventTo(sent, VERA_PHONE)).isEqualTo("comment");
    assertThat(sent).allSatisfy(push -> textIs(push, "Кому подарки?"));
  }

  @Test
  void aDeclineReachesTheAuthorAsOneDeclineWithTheReasonAndNoStatusPush() throws Exception {
    pushApplied(vera, comment(gifts, "Хорошая идея"));
    sentBefore();
    gateway.reset();

    pushApplied(boris, comment(gifts, "Уже есть в Списках", false, true));

    List<FakePushGateway.Push> sent = sentBefore();
    assertThat(sent)
        .extracting(FakePushGateway.Push::endpoint)
        .containsExactlyInAnyOrder(ANNA_PHONE, VERA_PHONE);
    assertThat(eventTo(sent, ANNA_PHONE)).isEqualTo("decline");
    assertThat(eventTo(sent, VERA_PHONE)).isEqualTo("comment");
    assertThat(sent).allSatisfy(push -> textIs(push, "Уже есть в Списках"));
  }

  @Test
  void aParticipantWithTheNotificationsSwitchOffHearsNothing() throws Exception {
    pushApplied(vera, comment(gifts, "Хорошая идея"));
    sentBefore();
    gateway.reset();
    PushDevices.switchNotifications(vera, false);

    pushApplied(boris, comment(gifts, "Давай обсудим"));

    assertThat(sentBefore()).extracting(FakePushGateway.Push::endpoint).containsExactly(ANNA_PHONE);
  }

  @Test
  void anAuthorWithTheNotificationsSwitchOffHearsNothing() throws Exception {
    PushDevices.switchNotifications(anna, false);

    pushApplied(boris, move(gifts, "done"));

    // The marker's push goes to Anna too, so it is waited for on Vera's comment instead.
    pushApplied(boris, comment(marker, "Маркер"));
    pushApplied(vera, comment(marker, "Маркер"));
    gateway.awaitPush(push -> push.endpoint().equals(BORIS_PHONE));
    assertThat(gateway.endpoints()).containsExactly(BORIS_PHONE);
  }

  // --- helpers ---

  static String idea(UUID id, String authorId, String title) {
    return SyncRequests.upsert(
        "idea",
        id,
        "{\"authorId\":\"%s\",\"title\":\"%s\",\"status\":\"new\"}".formatted(authorId, title));
  }

  static String move(UUID id, String status) {
    return SyncRequests.upsert("idea", id, "{\"status\":\"%s\"}".formatted(status));
  }

  static String comment(UUID idea, String text, boolean asksAuthor, boolean declines) {
    return SyncRequests.upsert(
        "idea_comment",
        UUID.randomUUID(),
        """
        {"ideaId":"%s","text":"%s","asksAuthor":%s,"declines":%s}
        """
            .formatted(idea, text, asksAuthor, declines));
  }

  static String comment(UUID idea, String text) {
    return comment(idea, text, false, false);
  }

  static String eventTo(List<FakePushGateway.Push> sent, String endpoint) {
    return sent.stream()
        .filter(push -> push.endpoint().equals(endpoint))
        .findFirst()
        .orElseThrow()
        .payloadJson()
        .get("event")
        .asText();
  }

  static void textIs(FakePushGateway.Push push, String text) {
    assertThat(push.payloadJson().get("text").asText()).isEqualTo(text);
  }

  static void developer(Browser device, boolean on) throws Exception {
    device
        .patchJson("/api/members/me", "{\"developer\":%s}".formatted(on))
        .andExpect(status().isOk());
  }

  /**
   * The pushes sent for what the test did, once they all have been: Boris moves Anna's marker Idea,
   * and its push to her, sent after every earlier one, is waited for and left out.
   */
  private List<FakePushGateway.Push> sentBefore() throws Exception {
    markerMoves++;
    String to = markerMoves % 2 == 1 ? "discussing" : "new";
    pushApplied(boris, move(marker, to));
    String markerUrl = "/ideas/" + marker;
    FakePushGateway.Push markerPush =
        gateway.awaitPush(
            push ->
                push.payloadJson().path("url").asText().equals(markerUrl)
                    && push.payloadJson().path("status").asText().equals(to));
    List<FakePushGateway.Push> all = gateway.pushes();
    assertThat(all).last().isEqualTo(markerPush);
    return all.subList(0, all.size() - 1);
  }
}
