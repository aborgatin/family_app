package io.github.aborgatin.familyapp.notifications;

import static io.github.aborgatin.familyapp.FakePushGateway.json;
import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.folderMute;
import static io.github.aborgatin.familyapp.LinkOperations.folderVisibility;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.LinkOperations.linksShown;
import static io.github.aborgatin.familyapp.LinkOperations.move;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FakePushGateway;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.PushDevices;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore;
import io.github.aborgatin.familyapp.links.VideoFiles;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.sync.Writes;
import java.time.Duration;
import java.time.Instant;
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
 * Notifications about Links (spec #235, ticket #264): the Links a Member adds to a Shared Folder
 * are gathered into one Batch, with the pauses of a List's, and sent to the other Member if they
 * turned «Ссылки» on. Members act through the sync push, an Assistant through {@link Writes};
 * pushes are observed on the fake gateway.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({
  PostgresTestcontainer.class,
  TestClock.Config.class,
  InMemoryLargeFileStore.Config.class,
  FakePushGateway.Config.class
})
class LinkNotificationsTest {

  static final String ANNA_PHONE = "https://web.push.apple.com/anna-phone";
  static final String BORIS_PHONE = "https://web.push.apple.com/boris-phone";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakePushGateway gateway;
  @Autowired TestClock clock;
  @Autowired SchedulerStep step;
  @Autowired Writes writes;

  Browser anna;
  Browser boris;
  final UUID cinema = UUID.randomUUID();
  final UUID food = UUID.randomUUID();

  /** Anna's Shared Folders «Кино» and «Еда»; she turned «Ссылки» on, Boris never chose. */
  @BeforeEach
  void annaSharesFoldersWithBoris() throws Exception {
    FreshInstallation.reset(jdbc);
    gateway.reset();
    clock.set(Instant.now());
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    for (Browser device : new Browser[] {anna, boris}) {
      PushDevices.switchNotifications(device, true);
    }
    PushDevices.subscribe(anna, ANNA_PHONE).andExpect(status().isNoContent());
    PushDevices.subscribe(boris, BORIS_PHONE).andExpect(status().isNoContent());
    pushApplied(
        anna, linksShown(true), folder(cinema, "Кино", "SHARED"), folder(food, "Еда", "SHARED"));
    step.run(); // nothing is pending yet
  }

  @Test
  void linksAddedInARowAreOneNotificationOnceTheMemberPausedNamedAsTheirRows() throws Exception {
    pushApplied(
        boris,
        titled(cinema, "Дюна", "Посмотреть вместе"),
        SyncRequests.upsert(
            "link",
            UUID.randomUUID(),
            "{\"folderId\":\"%s\",\"address\":\"https://example.com/2\",\"note\":\"Про пустыню\"}"
                .formatted(cinema)));
    later(Duration.ofSeconds(119));
    pushApplied(
        boris,
        link(UUID.randomUUID(), cinema, "https://example.com/3"),
        link(UUID.randomUUID(), cinema, "https://example.com/4"));
    later(Duration.ofSeconds(119));
    assertThat(gateway.pushes()).isEmpty();

    later(Duration.ofSeconds(1));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(payload(0))
        .isEqualTo(
            json(
                """
            {"type":"links","actorName":"Борис","actorGrammaticalGender":"MASCULINE",\
            "folderName":"Кино","linkNames":["Дюна","Про пустыню","https://example.com/3"],\
            "addedCount":4,"url":"/links/folders/%s"}"""
                    .formatted(cinema)));
    assertThat(gateway.pushes().get(0).ttl()).isEqualTo(Duration.ofHours(24));
    assertThat(gateway.pushes().get(0).urgency()).isEqualTo(Urgency.NORMAL);

    later(Duration.ofMinutes(10));
    assertThat(gateway.pushes()).hasSize(1);
  }

  /** A video from the phone (#267) is a Link like any other, by its name. */
  @Test
  void aVideoSavedAsALinkIsNamedToo() throws Exception {
    boris
        .postBytes(
            "/api/links/videos",
            VideoFiles.FORM,
            VideoFiles.form(
                Map.of("linkId", UUID.randomUUID().toString(), "folderId", cinema.toString()),
                VideoFiles.H264))
        .andExpect(status().isCreated());

    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(payload(0).get("linkNames")).isEqualTo(json("[\"Видео\"]"));
  }

  @Test
  void aBusyMemberIsStillSentTenMinutesAfterTheirFirstLink() throws Exception {
    for (int i = 1; i <= 6; i++) {
      pushApplied(boris, link(UUID.randomUUID(), cinema, "https://example.com/" + i));
      later(Duration.ofSeconds(90));
    }
    assertThat(gateway.pushes()).isEmpty(); // 9 minutes in, never quiet for 2

    pushApplied(boris, link(UUID.randomUUID(), cinema, "https://example.com/7"));
    later(Duration.ofSeconds(60));

    assertThat(gateway.pushes()).hasSize(1);
    assertThat(payload(0).get("addedCount").asInt()).isEqualTo(7);
  }

  @Test
  void eachFolderIsANotificationOfItsOwn() throws Exception {
    pushApplied(boris, link(UUID.randomUUID(), cinema, "https://example.com/film"));
    pushApplied(boris, link(UUID.randomUUID(), food, "https://example.com/soup"));

    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes())
        .extracting(push -> push.payloadJson().get("folderName").asText())
        .containsExactlyInAnyOrder("Кино", "Еда");
  }

  @Test
  void aMoveOutOfAPrivateFolderCountsAsAddedAndOneBetweenSharedFoldersDoesNot() throws Exception {
    UUID own = UUID.randomUUID();
    UUID film = UUID.randomUUID();
    pushApplied(
        boris, folder(own, "Борино", "PRIVATE"), link(film, own, "https://example.com/film"));
    later(Duration.ofMinutes(2));
    assertThat(gateway.pushes()).isEmpty();

    pushApplied(boris, move(film, cinema));
    later(Duration.ofMinutes(2));
    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(payload(0).get("folderName").asText()).isEqualTo("Кино");

    gateway.reset();
    pushApplied(boris, move(film, food));
    later(Duration.ofMinutes(2));
    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void linksFromAnAssistantSayWhichOne() throws Exception {
    pushApplied(boris, link(UUID.randomUUID(), cinema, "https://example.com/film"));
    writes.push(id(boris), "Claude", List.of(addition(cinema, "Дюна")));
    pushApplied(boris, link(UUID.randomUUID(), cinema, "https://example.com/last"));

    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes()).hasSize(1);
    assertThat(payload(0).get("addedCount").asInt()).isEqualTo(3);
    assertThat(payload(0).get("via").asText()).isEqualTo("Claude");
  }

  @Test
  void anImportSendsNothing() throws Exception {
    writes.pushQuietly(id(boris), "Claude", List.of(addition(cinema, "Дюна")));

    later(Duration.ofMinutes(10));

    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void linksDeletedOrMovedOutByThenAreLeftOut() throws Exception {
    UUID deleted = UUID.randomUUID();
    UUID moved = UUID.randomUUID();
    pushApplied(
        boris,
        link(deleted, cinema, "https://example.com/deleted"),
        link(moved, cinema, "https://example.com/moved"),
        titled(cinema, "Дюна", null),
        SyncRequests.delete("link", deleted),
        move(moved, food));

    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(payload(0).get("linkNames")).isEqualTo(json("[\"Дюна\"]"));
    assertThat(payload(0).get("addedCount").asInt()).isEqualTo(1);

    gateway.reset();
    UUID typo = UUID.randomUUID();
    pushApplied(
        boris, link(typo, cinema, "https://example.com/typo"), SyncRequests.delete("link", typo));
    later(Duration.ofMinutes(2));
    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void nothingIsSentAboutAFolderGoneOrPrivateByThen() throws Exception {
    pushApplied(
        boris,
        link(UUID.randomUUID(), cinema, "https://example.com/film"),
        link(UUID.randomUUID(), food, "https://example.com/soup"));
    pushApplied(anna, folderVisibility(cinema, "PRIVATE"), SyncRequests.delete("folder", food));

    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void aMemberIsNeverToldOfALinkTheySavedThemselves() throws Exception {
    // Boris's Link goes Private with Anna's Folder, and she moves it on into a Shared one.
    UUID film = UUID.randomUUID();
    pushApplied(boris, linksShown(true), link(film, cinema, "https://example.com/film"));
    pushApplied(anna, folderVisibility(cinema, "PRIVATE"));
    pushApplied(anna, move(film, food));

    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void onlyAMemberWhoTurnedLinksOnIsTold() throws Exception {
    pushApplied(anna, link(UUID.randomUUID(), cinema, "https://example.com/1"));
    later(Duration.ofMinutes(2));
    assertThat(gateway.pushes()).isEmpty(); // Boris never chose

    // He moves the Module on his Home, which stores his choice without saying whether it shows.
    UUID choice = UUID.randomUUID();
    pushApplied(
        boris,
        SyncRequests.upsert("module_choice", choice, "{\"module\":\"links\",\"position\":1}"));
    pushApplied(anna, link(UUID.randomUUID(), cinema, "https://example.com/2"));
    later(Duration.ofMinutes(2));
    assertThat(gateway.pushes()).isEmpty();

    pushApplied(boris, SyncRequests.upsert("module_choice", choice, "{\"shown\":true}"));
    pushApplied(anna, link(UUID.randomUUID(), cinema, "https://example.com/3"));
    later(Duration.ofMinutes(2));
    assertThat(gateway.endpoints()).containsExactly(BORIS_PHONE);

    gateway.reset();
    pushApplied(anna, link(UUID.randomUUID(), cinema, "https://example.com/4"));
    pushApplied(boris, SyncRequests.upsert("module_choice", choice, "{\"shown\":false}"));
    later(Duration.ofMinutes(2));
    assertThat(gateway.pushes()).isEmpty(); // off when it is sent
  }

  @Test
  void anEditSendsNothingAndTheNameIsTheOneAtSendTime() throws Exception {
    UUID film = UUID.randomUUID();
    pushApplied(boris, link(film, cinema, "https://example.com/film"));
    pushApplied(boris, SyncRequests.upsert("link", film, "{\"title\":\"Дюна\"}"));
    later(Duration.ofMinutes(2));
    assertThat(payload(0).get("linkNames")).isEqualTo(json("[\"Дюна\"]"));

    gateway.reset();
    pushApplied(boris, SyncRequests.upsert("link", film, "{\"title\":\"Дюна 2\"}"));
    later(Duration.ofMinutes(10));
    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void aLongNameIsCutAndANoteOfSeveralLinesIsOneLine() throws Exception {
    pushApplied(
        boris,
        link(UUID.randomUUID(), cinema, "https://example.com/" + "a".repeat(3000)),
        SyncRequests.upsert(
            "link",
            UUID.randomUUID(),
            "{\"folderId\":\"%s\",\"address\":\"https://example.com/2\",\"note\":\"Раз\\n\\nдва\"}"
                .formatted(cinema)));

    later(Duration.ofMinutes(2));

    assertThat(payload(0).get("linkNames").get(0).asText())
        .isEqualTo("https://example.com/" + "a".repeat(100) + "…");
    assertThat(payload(0).get("linkNames").get(1).asText()).isEqualTo("Раз два");
  }

  @Test
  void aMutedFolderSendsNothingNotEvenABatchAlreadyPending() throws Exception {
    pushApplied(boris, link(UUID.randomUUID(), cinema, "https://example.com/film"));
    pushApplied(boris, link(UUID.randomUUID(), food, "https://example.com/soup"));
    UUID mute = UUID.randomUUID();
    pushApplied(anna, folderMute(mute, cinema));

    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes()).hasSize(1);
    assertThat(payload(0).get("folderName").asText()).isEqualTo("Еда");

    gateway.reset();
    pushApplied(anna, SyncRequests.delete("folder_mute", mute));
    pushApplied(boris, link(UUID.randomUUID(), cinema, "https://example.com/film-2"));
    later(Duration.ofMinutes(2));
    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
  }

  @Test
  void aMuteIsItsMembersOnly() throws Exception {
    pushApplied(boris, linksShown(true));
    pushApplied(anna, folderMute(UUID.randomUUID(), cinema));

    pushApplied(anna, link(UUID.randomUUID(), cinema, "https://example.com/film"));
    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).containsExactly(BORIS_PHONE);
  }

  // --- helpers ---

  /** Saves a Link with a title, and a note unless {@code null}. */
  static String titled(UUID folderId, String title, String note) {
    return SyncRequests.upsert(
        "link",
        UUID.randomUUID(),
        "{\"folderId\":\"%s\",\"address\":\"https://example.com\",\"title\":\"%s\",\"note\":%s}"
            .formatted(folderId, title, note == null ? "null" : "\"" + note + "\""));
  }

  /** A Link added through an Assistant: a write as {@code sync.Writes} takes it. */
  static Write addition(UUID folderId, String title) {
    return Write.upsert(
        "link",
        UUID.randomUUID(),
        Map.of(
            "folderId",
            folderId.toString(),
            "address",
            "https://example.com/claude",
            "title",
            title));
  }

  static UUID id(Browser member) throws Exception {
    return UUID.fromString(SyncRequests.memberId(member));
  }

  /** The payload of the {@code n}th push. */
  JsonNode payload(int n) {
    return gateway.pushes().get(n).payloadJson();
  }

  /** Moves the clock on and runs the scheduler step, as the schedule would. */
  void later(Duration duration) {
    clock.set(clock.instant().plus(duration));
    step.run();
  }
}
