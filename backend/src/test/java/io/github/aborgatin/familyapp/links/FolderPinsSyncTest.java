package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.folderPin;
import static io.github.aborgatin.familyapp.LinkOperations.folderVisibility;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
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
 * Pins of Folders through the sync push and pull (spec #235, ticket #262): each Member's own, as
 * the Pins of Lists.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class FolderPinsSyncTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  Browser boris;
  final UUID cinema = UUID.randomUUID();

  @BeforeEach
  void annaSharesAFolder() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    pushApplied(anna, folder(cinema, "Кино", "SHARED"));
  }

  @Test
  void aPinReachesItsMembersOtherDeviceAndNeverTheOtherMember() throws Exception {
    UUID pin = UUID.randomUUID();
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));

    pushApplied(anna, folderPin(pin, cinema));

    assertThat(SyncRequests.fields(SyncRequests.loginAnna(mvc), "folder_pin", pin))
        .isEqualTo(Map.of("folderId", cinema.toString()));
    assertThat(SyncRequests.change(boris, before, "folder_pin", pin)).isNull();
    SyncRequests.push(boris, folderPin(pin, cinema), SyncRequests.delete("folder_pin", pin))
        .andExpect(
            jsonPath(
                "$.results[*].code", contains("folder_pin.not_found", "folder_pin.not_found")));

    pushApplied(anna, SyncRequests.delete("folder_pin", pin));

    assertThat(SyncRequests.change(anna, before, "folder_pin", pin)).containsEntry("deleted", true);
    assertThat(SyncRequests.change(boris, before, "folder_pin", pin)).isNull();
  }

  @Test
  void onlyAFolderTheMemberSeesIsPinned() throws Exception {
    UUID secret = UUID.randomUUID();
    pushApplied(anna, folder(secret, "Подарок", "PRIVATE"));

    pushApplied(anna, folderPin(UUID.randomUUID(), secret));
    SyncRequests.push(
            boris,
            folderPin(UUID.randomUUID(), secret),
            folderPin(UUID.randomUUID(), UUID.randomUUID()),
            SyncRequests.upsert("folder_pin", UUID.randomUUID(), "{}"))
        .andExpect(
            jsonPath(
                "$.results[*].code",
                contains("folder.not_found", "folder.not_found", "validation.failed")));
  }

  @Test
  void aPinOutlivesItsFolderBeingPrivateButNotItsDeletion() throws Exception {
    UUID pin = UUID.randomUUID();
    pushApplied(boris, folderPin(pin, cinema));
    long pinned = SyncRequests.version(SyncRequests.pull(boris, 0));

    pushApplied(anna, folderVisibility(cinema, "PRIVATE"));
    assertThat(SyncRequests.change(boris, pinned, "folder_pin", pin)).isNull();
    assertThat(SyncRequests.fields(boris, "folder_pin", pin)).isNotNull();

    pushApplied(anna, SyncRequests.delete("folder", cinema));
    assertThat(SyncRequests.change(boris, pinned, "folder_pin", pin))
        .containsEntry("deleted", true);
    SyncRequests.push(anna, folderPin(UUID.randomUUID(), cinema))
        .andExpect(jsonPath("$.results[*].status", contains("ignored")));
  }
}
