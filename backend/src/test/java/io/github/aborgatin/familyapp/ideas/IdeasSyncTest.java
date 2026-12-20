package io.github.aborgatin.familyapp.ideas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import java.time.Instant;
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
 * Ideas (spec #189 "Data", "Push rules", ticket #191): the {@code idea} table of the push and pull.
 * A Member suggests an Idea, both Members pull it; only its author fixes or deletes it, and only
 * while it is {@code new}. Any Member moves it between {@code new}, {@code discussing}, {@code
 * in_progress} and {@code done} (ticket #194), and each move is its latest activity.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class IdeasSyncTest {

  static final String IDEA = "idea";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  Browser anna;
  Browser boris;
  String annaId;

  @BeforeEach
  void twoMembers() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.set(Instant.parse("2026-12-10T09:30:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    annaId = SyncRequests.memberId(anna);
  }

  String newIdea(String author, String title, String details) {
    return SyncRequests.upsert(
        IDEA,
        UUID.randomUUID(),
        """
        {"authorId":"%s","title":"%s","details":"%s","status":"new"}
        """
            .formatted(author, title, details));
  }

  String newIdeaWithId(UUID id, String title) {
    return SyncRequests.upsert(
        IDEA,
        id,
        """
        {"authorId":"%s","title":"%s","details":"Список идей","status":"new"}
        """
            .formatted(annaId, title));
  }

  UUID annasIdea() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            IDEA,
            id,
            """
            {"authorId":"%s","title":"Подарки","details":"Список идей","status":"new"}
            """
                .formatted(annaId)));
    return id;
  }

  void setStatus(UUID idea, String status) throws Exception {
    SyncRequests.pushApplied(
        boris, SyncRequests.upsert(IDEA, idea, "{\"status\":\"%s\"}".formatted(status)));
  }

  @Test
  void aMemberSuggestsAnIdeaAndTheOtherPullsIt() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            IDEA,
            id,
            """
            {"authorId":"%s","title":" Подарки ко дням рождения ","details":" Чтобы не забыть ",
             "status":"new"}
            """
                .formatted(annaId)));

    assertThat(SyncRequests.fields(boris, IDEA, id))
        .containsEntry("authorId", annaId)
        .containsEntry("title", "Подарки ко дням рождения")
        .containsEntry("details", "Чтобы не забыть")
        .containsEntry("status", "new")
        .containsEntry("createdAt", "2026-12-10T09:30:00Z")
        .containsEntry("lastActivityAt", "2026-12-10T09:30:00Z");
  }

  @Test
  void detailsAreOptionalAndAMissingStatusIsNew() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            IDEA, id, "{\"authorId\":\"%s\",\"title\":\"Подарки\"}".formatted(annaId)));

    assertThat(SyncRequests.fields(boris, IDEA, id))
        .containsEntry("details", null)
        .containsEntry("status", "new");
  }

  @Test
  void anIdeaNamesItsAuthor() throws Exception {
    SyncRequests.push(anna, SyncRequests.upsert(IDEA, UUID.randomUUID(), "{\"title\":\"Подарки\"}"))
        .andExpect(jsonPath("$.results[0].code").value("validation.failed"))
        .andExpect(jsonPath("$.results[0].params.errors[0].field").value("authorId"))
        .andExpect(jsonPath("$.results[0].params.errors[0].code").value("required"));
  }

  @Test
  void anIdeaIsCreatedOnlyByItsAuthor() throws Exception {
    SyncRequests.push(boris, newIdea(annaId, "Подарки", ""))
        .andExpect(jsonPath("$.results[0].status").value("rejected"))
        .andExpect(jsonPath("$.results[0].code").value("idea.not_author"));
  }

  @Test
  void anIdeaIsCreatedOnlyAsNew() throws Exception {
    String idea =
        SyncRequests.upsert(
            IDEA,
            UUID.randomUUID(),
            "{\"authorId\":\"%s\",\"title\":\"Подарки\",\"status\":\"in_progress\"}"
                .formatted(annaId));

    SyncRequests.push(anna, idea).andExpect(jsonPath("$.results[0].code").value("idea.not_new"));
  }

  /** The create's answer was lost and the Outbox sends it again, after the Idea moved on (S3). */
  @Test
  void aCreateSentAgainChangesNothing() throws Exception {
    UUID id = UUID.randomUUID();
    String create =
        SyncRequests.upsert(
            IDEA,
            id,
            """
            {"authorId":"%s","title":"Подарки","details":"Список идей","status":"new"}
            """
                .formatted(annaId));
    SyncRequests.pushApplied(anna, create);
    setStatus(id, "discussing");
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));
    clock.set(Instant.parse("2026-12-11T10:00:00Z"));

    SyncRequests.push(anna, create).andExpect(jsonPath("$.results[0].status").value("applied"));

    assertThat(SyncRequests.change(boris, before, IDEA, id)).isNull();
    assertThat(SyncRequests.fields(boris, IDEA, id)).containsEntry("status", "discussing");
  }

  @Test
  void aCreateSentAgainWithoutDetailsChangesNothing() throws Exception {
    UUID id = UUID.randomUUID();
    String create =
        SyncRequests.upsert(
            IDEA,
            id,
            "{\"authorId\":\"%s\",\"title\":\"Подарки\",\"status\":\"new\"}".formatted(annaId));
    SyncRequests.pushApplied(anna, create);
    setStatus(id, "done");

    SyncRequests.push(anna, create).andExpect(jsonPath("$.results[0].status").value("applied"));

    assertThat(SyncRequests.fields(boris, IDEA, id)).containsEntry("status", "done");
  }

  /** Only what is stored makes a create sent again: another title is still an edit. */
  @Test
  void anUpsertCarryingTheAuthorButAnotherTitleIsAnEdit() throws Exception {
    UUID id = annasIdea();
    setStatus(id, "discussing");

    SyncRequests.push(anna, newIdeaWithId(id, "Другое"))
        .andExpect(jsonPath("$.results[0].code").value("idea.not_new"));
  }

  @Test
  void theTitleIsNotBlank() throws Exception {
    SyncRequests.push(anna, newIdea(annaId, "  ", "Детали"))
        .andExpect(jsonPath("$.results[0].code").value("idea.title_blank"));
    SyncRequests.push(
            anna,
            SyncRequests.upsert(IDEA, UUID.randomUUID(), "{\"authorId\":\"%s\"}".formatted(annaId)))
        .andExpect(jsonPath("$.results[0].code").value("idea.title_blank"));

    UUID id = annasIdea();
    SyncRequests.push(anna, SyncRequests.upsert(IDEA, id, "{\"title\":\" \"}"))
        .andExpect(jsonPath("$.results[0].code").value("idea.title_blank"));
  }

  @Test
  void theTitleIsUpTo120CharactersAndTheDetailsUpTo4000() throws Exception {
    // Code points, not UTF-16 units: an emoji is one character.
    String title = "😀".repeat(120);
    String details = "д".repeat(4000);

    SyncRequests.pushApplied(anna, newIdea(annaId, title, details));
    SyncRequests.push(
            anna, newIdea(annaId, title + "a", details), newIdea(annaId, title, details + "a"))
        .andExpect(jsonPath("$.results[0].code").value("idea.too_long"))
        .andExpect(jsonPath("$.results[1].code").value("idea.too_long"));
  }

  @Test
  void theAuthorFixesTheTitleAndDetailsWhileTheIdeaIsNew() throws Exception {
    UUID id = annasIdea();
    clock.set(Instant.parse("2026-12-11T10:00:00Z"));

    SyncRequests.pushApplied(
        anna, SyncRequests.upsert(IDEA, id, "{\"title\":\"Подарки детям\",\"details\":\"\"}"));

    assertThat(SyncRequests.fields(boris, IDEA, id))
        .containsEntry("title", "Подарки детям")
        .containsEntry("details", null)
        .containsEntry("createdAt", "2026-12-10T09:30:00Z")
        .containsEntry("lastActivityAt", "2026-12-10T09:30:00Z");
  }

  @Test
  void onlyTheAuthorChangesTheTitleOrDetails() throws Exception {
    UUID id = annasIdea();

    SyncRequests.push(
            boris,
            SyncRequests.upsert(IDEA, id, "{\"title\":\"Другое\"}"),
            SyncRequests.upsert(IDEA, id, "{\"details\":\"Другое\"}"))
        .andExpect(jsonPath("$.results[0].code").value("idea.not_author"))
        .andExpect(jsonPath("$.results[1].code").value("idea.not_author"));

    assertThat(SyncRequests.fields(anna, IDEA, id))
        .containsEntry("title", "Подарки")
        .containsEntry("details", "Список идей");
  }

  @Test
  void theTitleAndDetailsChangeOnlyWhileTheIdeaIsNew() throws Exception {
    UUID id = annasIdea();
    setStatus(id, "discussing");

    SyncRequests.push(
            anna,
            SyncRequests.upsert(IDEA, id, "{\"title\":\"Другое\"}"),
            SyncRequests.upsert(IDEA, id, "{\"details\":\"Другое\"}"))
        .andExpect(jsonPath("$.results[0].code").value("idea.not_new"))
        .andExpect(jsonPath("$.results[1].code").value("idea.not_new"));
  }

  @Test
  void theAuthorDeletesTheIdeaWhileItIsNew() throws Exception {
    UUID id = annasIdea();
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));

    SyncRequests.pushApplied(anna, SyncRequests.delete(IDEA, id));

    assertThat(SyncRequests.change(boris, before, IDEA, id)).containsEntry("deleted", true);
  }

  @Test
  void onlyTheAuthorDeletesAnIdeaAndOnlyWhileItIsNew() throws Exception {
    UUID id = annasIdea();

    SyncRequests.push(boris, SyncRequests.delete(IDEA, id))
        .andExpect(jsonPath("$.results[0].code").value("idea.not_author"));
    setStatus(id, "in_progress");
    SyncRequests.push(anna, SyncRequests.delete(IDEA, id))
        .andExpect(jsonPath("$.results[0].code").value("idea.not_new"));

    assertThat(SyncRequests.fields(boris, IDEA, id)).isNotNull();
  }

  @Test
  void anyMemberMovesTheStatusAndEachMoveIsTheLatestActivity() throws Exception {
    UUID id = annasIdea();
    clock.set(Instant.parse("2026-12-11T10:00:00Z"));

    setStatus(id, "discussing");

    assertThat(SyncRequests.fields(anna, IDEA, id))
        .containsEntry("status", "discussing")
        .containsEntry("createdAt", "2026-12-10T09:30:00Z")
        .containsEntry("lastActivityAt", "2026-12-11T10:00:00Z");

    clock.set(Instant.parse("2026-12-12T11:00:00Z"));
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(IDEA, id, "{\"status\":\"in_progress\"}"),
        SyncRequests.upsert(IDEA, id, "{\"status\":\"done\"}"));

    assertThat(SyncRequests.fields(boris, IDEA, id))
        .containsEntry("status", "done")
        .containsEntry("lastActivityAt", "2026-12-12T11:00:00Z");
  }

  @Test
  void theStatusMovesBackToo() throws Exception {
    UUID id = annasIdea();
    setStatus(id, "done");
    clock.set(Instant.parse("2026-12-13T08:00:00Z"));

    setStatus(id, "new");

    assertThat(SyncRequests.fields(anna, IDEA, id))
        .containsEntry("status", "new")
        .containsEntry("lastActivityAt", "2026-12-13T08:00:00Z");
  }

  @Test
  void theSameStatusAgainIsNoActivity() throws Exception {
    UUID id = annasIdea();
    clock.set(Instant.parse("2026-12-11T10:00:00Z"));

    setStatus(id, "new");

    assertThat(SyncRequests.fields(anna, IDEA, id))
        .containsEntry("lastActivityAt", "2026-12-10T09:30:00Z");
  }

  @Test
  void declinedIsNeverPushedAsAStatus() throws Exception {
    UUID id = annasIdea();

    SyncRequests.push(anna, SyncRequests.upsert(IDEA, id, "{\"status\":\"declined\"}"))
        .andExpect(jsonPath("$.results[0].status").value("rejected"))
        .andExpect(jsonPath("$.results[0].code").value("idea.decline_needs_reason"));
    SyncRequests.push(anna, SyncRequests.upsert(IDEA, id, "{\"status\":\"maybe\"}"))
        .andExpect(jsonPath("$.results[0].status").value("rejected"))
        .andExpect(jsonPath("$.results[0].code").value("validation.failed"));

    assertThat(SyncRequests.fields(boris, IDEA, id)).containsEntry("status", "new");
  }

  @Test
  void movedBackToNewTheAuthorFixesAndDeletesItAgain() throws Exception {
    UUID id = annasIdea();
    setStatus(id, "discussing");
    setStatus(id, "new");

    SyncRequests.pushApplied(anna, SyncRequests.upsert(IDEA, id, "{\"title\":\"Подарки детям\"}"));
    assertThat(SyncRequests.fields(boris, IDEA, id)).containsEntry("title", "Подарки детям");

    SyncRequests.pushApplied(anna, SyncRequests.delete(IDEA, id));
  }

  @Test
  void aStatusMoveAndAnEditInOnePushFollowTheStoredStatus() throws Exception {
    UUID id = annasIdea();

    SyncRequests.push(
            anna, SyncRequests.upsert(IDEA, id, "{\"title\":\"Другое\",\"status\":\"done\"}"))
        .andExpect(jsonPath("$.results[0].status").value("applied"));

    assertThat(SyncRequests.fields(boris, IDEA, id))
        .containsEntry("title", "Другое")
        .containsEntry("status", "done");
  }

  @Test
  void aDeletedMembersIdeasStay() throws Exception {
    UUID id = annasIdea();

    jdbc.update("UPDATE member SET deleted = TRUE WHERE id = ?", UUID.fromString(annaId));

    assertThat(SyncRequests.fields(boris, IDEA, id)).containsEntry("authorId", annaId);
  }
}
