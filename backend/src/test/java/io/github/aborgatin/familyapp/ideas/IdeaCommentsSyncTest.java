package io.github.aborgatin.familyapp.ideas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * An Idea's Discussion (spec #189 "Data", "Push rules", ticket #192): the {@code idea_comment}
 * table of the push and pull. Comments are append-only; a Question to the author comes only from
 * another Member; a comment that declines the Idea sets its status to {@code declined} after it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class IdeaCommentsSyncTest {

  static final String IDEA = "idea";
  static final String COMMENT = "idea_comment";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  Browser anna;
  Browser boris;
  String annaId;
  String borisId;
  UUID idea;

  @BeforeEach
  void annasIdea() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.set(Instant.parse("2026-12-10T09:30:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    annaId = SyncRequests.memberId(anna);
    borisId = SyncRequests.memberId(boris);
    idea = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            IDEA,
            idea,
            "{\"authorId\":\"%s\",\"title\":\"Подарки\",\"status\":\"new\"}".formatted(annaId)));
  }

  /** A plain comment: without {@code asksAuthor} and {@code declines}, so both false. */
  static String comment(UUID id, UUID idea, String author, String text) {
    return SyncRequests.upsert(
        COMMENT,
        id,
        """
        {"ideaId":"%s","authorId":"%s","text":"%s"}
        """
            .formatted(idea, author, text));
  }

  static String comment(
      UUID id, UUID idea, String author, String text, boolean asksAuthor, boolean declines) {
    return SyncRequests.upsert(
        COMMENT,
        id,
        """
        {"ideaId":"%s","authorId":"%s","text":"%s","asksAuthor":%s,"declines":%s}
        """
            .formatted(idea, author, text, asksAuthor, declines));
  }

  @Test
  void aMemberCommentsAndTheOtherPullsIt() throws Exception {
    UUID id = UUID.randomUUID();
    clock.set(Instant.parse("2026-12-11T10:12:00Z"));

    SyncRequests.pushApplied(boris, comment(id, idea, borisId, " Давай обсудим "));

    assertThat(SyncRequests.fields(anna, COMMENT, id))
        .containsEntry("ideaId", idea.toString())
        .containsEntry("authorId", borisId)
        .containsEntry("text", "Давай обсудим")
        .containsEntry("asksAuthor", false)
        .containsEntry("declines", false)
        .containsEntry("createdAt", "2026-12-11T10:12:00Z");
  }

  @Test
  void theWriterIsThePushingMember() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(boris, comment(id, idea, annaId, "От имени Анны?"));

    assertThat(SyncRequests.fields(anna, COMMENT, id)).containsEntry("authorId", borisId);
  }

  @Test
  void aCommentNeverChanges() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(boris, comment(id, idea, borisId, "Давай обсудим"));
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));
    clock.set(Instant.parse("2026-12-11T10:12:00Z"));

    SyncRequests.pushApplied(boris, comment(id, idea, borisId, "Другое", true, true));

    assertThat(SyncRequests.change(anna, before, COMMENT, id)).isNull();
    assertThat(SyncRequests.fields(anna, COMMENT, id))
        .containsEntry("text", "Давай обсудим")
        .containsEntry("asksAuthor", false)
        .containsEntry("declines", false)
        .containsEntry("createdAt", "2026-12-10T09:30:00Z");
    assertThat(SyncRequests.fields(anna, IDEA, idea)).containsEntry("status", "new");
  }

  @Test
  void aCommentIsNeverDeleted() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(boris, comment(id, idea, borisId, "Давай обсудим"));

    SyncRequests.push(boris, SyncRequests.delete(COMMENT, id))
        .andExpect(jsonPath("$.results[0].status").value("rejected"))
        .andExpect(jsonPath("$.results[0].code").value("sync.read_only"));

    assertThat(SyncRequests.change(anna, 0, COMMENT, id)).containsEntry("deleted", false);
  }

  @Test
  void theTextIsNotBlankAndUpTo4000Characters() throws Exception {
    // Code points, not UTF-16 units: an emoji is one character.
    SyncRequests.pushApplied(boris, comment(UUID.randomUUID(), idea, borisId, "😀".repeat(4000)));

    SyncRequests.push(
            boris,
            comment(UUID.randomUUID(), idea, borisId, "  "),
            comment(UUID.randomUUID(), idea, borisId, "д".repeat(4001)))
        .andExpect(jsonPath("$.results[0].code").value("validation.failed"))
        .andExpect(jsonPath("$.results[1].code").value("idea.too_long"));
  }

  @Test
  void aCommentNeedsAnIdea() throws Exception {
    SyncRequests.push(boris, comment(UUID.randomUUID(), UUID.randomUUID(), borisId, "Да"))
        .andExpect(jsonPath("$.results[0].code").value("validation.failed"))
        .andExpect(jsonPath("$.results[0].params.errors[0].field").value("ideaId"))
        .andExpect(jsonPath("$.results[0].params.errors[0].code").value("value.invalid"));
  }

  @Test
  void onlyAnotherMemberAsksTheAuthor() throws Exception {
    UUID question = UUID.randomUUID();

    SyncRequests.push(anna, comment(UUID.randomUUID(), idea, annaId, "Сама себе?", true, false))
        .andExpect(jsonPath("$.results[0].status").value("rejected"))
        .andExpect(jsonPath("$.results[0].code").value("idea.question_from_author"));
    SyncRequests.pushApplied(boris, comment(question, idea, borisId, "Кому подарки?", true, false));

    assertThat(SyncRequests.fields(anna, COMMENT, question)).containsEntry("asksAuthor", true);
  }

  @Test
  void eachCommentIsTheIdeasLatestActivity() throws Exception {
    clock.set(Instant.parse("2026-12-11T10:12:00Z"));

    SyncRequests.pushApplied(boris, comment(UUID.randomUUID(), idea, borisId, "Давай"));

    assertThat(SyncRequests.fields(anna, IDEA, idea))
        .containsEntry("status", "new")
        .containsEntry("lastActivityAt", "2026-12-11T10:12:00Z");
  }

  @Test
  void aDecliningCommentDeclinesTheIdeaAfterIt() throws Exception {
    UUID reason = UUID.randomUUID();
    clock.set(Instant.parse("2026-12-11T10:12:00Z"));

    SyncRequests.pushApplied(
        boris, comment(reason, idea, borisId, "Уже есть в Списках", false, true));

    Map<String, Object> comment = SyncRequests.change(anna, 0, COMMENT, reason);
    Map<String, Object> declined = SyncRequests.change(anna, 0, IDEA, idea);
    assertThat(declined.get("fields"))
        .asInstanceOf(InstanceOfAssertFactories.MAP)
        .containsEntry("status", "declined")
        .containsEntry("lastActivityAt", "2026-12-11T10:12:00Z");
    assertThat(((Number) declined.get("version")).longValue())
        .isGreaterThan(((Number) comment.get("version")).longValue());
  }

  @Test
  void deletingAnIdeaDeletesItsComments() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, comment(id, idea, annaId, "Подробнее потом"));
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));

    SyncRequests.pushApplied(anna, SyncRequests.delete(IDEA, idea));

    assertThat(SyncRequests.change(boris, before, COMMENT, id)).containsEntry("deleted", true);
    SyncRequests.push(boris, comment(UUID.randomUUID(), idea, borisId, "Поздно"))
        .andExpect(jsonPath("$.results[0].status").value("ignored"));
  }
}
