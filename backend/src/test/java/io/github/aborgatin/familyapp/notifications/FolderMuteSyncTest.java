package io.github.aborgatin.familyapp.notifications;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.folderMute;
import static io.github.aborgatin.familyapp.LinkOperations.folderVisibility;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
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
 * Mutes of Folders through the sync push and pull (spec #235, ticket #264): a per-Member row saying
 * «Без уведомлений» for one Shared Folder, as {@link MuteSyncTest} has them for Lists. Every test
 * starts with Anna's Shared Folder «Кино».
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class FolderMuteSyncTest {

  static final String TABLE = "folder_mute";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  Browser boris;
  final UUID cinema = UUID.randomUUID();
  final UUID annasMute = UUID.randomUUID();
  final UUID borisMute = UUID.randomUUID();

  @BeforeEach
  void annaAndBorisShareAFolder() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    pushApplied(anna, folder(cinema, "Кино", "SHARED"));
  }

  @Test
  void aMuteReachesItsMembersOtherDevicesAndNeverTheOtherMember() throws Exception {
    pushApplied(anna, folderMute(annasMute, cinema));

    assertThat(SyncRequests.fields(SyncRequests.loginAnna(mvc), TABLE, annasMute))
        .containsEntry("folderId", cinema.toString())
        .hasSize(1);
    assertThat(SyncRequests.change(boris, 0, TABLE, annasMute)).isNull();
    SyncRequests.push(boris, folderMute(annasMute, cinema), SyncRequests.delete(TABLE, annasMute))
        .andExpect(
            jsonPath(
                "$.results[*].code", contains("folder_mute.not_found", "folder_mute.not_found")));

    pushApplied(anna, SyncRequests.delete(TABLE, annasMute));
    assertThat(SyncRequests.change(boris, 0, TABLE, annasMute)).isNull();
  }

  @Test
  void onlyASharedFolderTheMemberSeesCanBeMuted() throws Exception {
    UUID annasOwn = UUID.randomUUID();
    UUID borisOwn = UUID.randomUUID();
    pushApplied(anna, folder(annasOwn, "Анино", "PRIVATE"));
    pushApplied(boris, folder(borisOwn, "Борино", "PRIVATE"));

    SyncRequests.push(
            anna,
            folderMute(UUID.randomUUID(), annasOwn),
            folderMute(UUID.randomUUID(), borisOwn),
            folderMute(UUID.randomUUID(), UUID.randomUUID()),
            SyncRequests.upsert(TABLE, UUID.randomUUID(), "{}"))
        .andExpect(
            jsonPath(
                "$.results[*].code",
                contains(
                    "folder_mute.private_folder",
                    "folder.not_found",
                    "folder.not_found",
                    "validation.failed")));

    assertThat(SyncRequests.changes(anna, TABLE)).isEmpty();
  }

  @Test
  void aMutePushedAgainChangesNothingAndOneDeletedStaysDeleted() throws Exception {
    pushApplied(anna, folderMute(annasMute, cinema));
    long muted = SyncRequests.version(SyncRequests.pull(anna, 0));

    pushApplied(anna, folderMute(annasMute, cinema));
    assertThat(SyncRequests.change(anna, muted, TABLE, annasMute)).isNull();

    pushApplied(anna, SyncRequests.delete(TABLE, annasMute));
    assertThat(SyncRequests.change(anna, muted, TABLE, annasMute)).containsEntry("deleted", true);
    SyncRequests.push(anna, folderMute(annasMute, cinema))
        .andExpect(jsonPath("$.results[*].status", contains("ignored")));
  }

  @Test
  void aFolderMadePrivateTakesItsMutesAndSharedAgainNobodyIsMuted() throws Exception {
    long[] muted = bothMute();

    pushApplied(anna, folderVisibility(cinema, "PRIVATE"));
    pushApplied(anna, folderVisibility(cinema, "SHARED"));

    assertBothMutesGone(muted);
  }

  @Test
  void aDeletedFolderTakesItsMutesAndMutingItLaterIsIgnored() throws Exception {
    long[] muted = bothMute();

    pushApplied(anna, SyncRequests.delete("folder", cinema));

    assertBothMutesGone(muted);
    SyncRequests.push(boris, folderMute(UUID.randomUUID(), cinema))
        .andExpect(jsonPath("$.results[*].status", contains("ignored")));
  }

  /** Both Members Mute «Кино»; the Versions Anna's and Boris's phones then have. */
  private long[] bothMute() throws Exception {
    pushApplied(anna, folderMute(annasMute, cinema));
    pushApplied(boris, folderMute(borisMute, cinema));
    return new long[] {
      SyncRequests.version(SyncRequests.pull(anna, 0)),
      SyncRequests.version(SyncRequests.pull(boris, 0))
    };
  }

  private void assertBothMutesGone(long[] muted) throws Exception {
    assertThat(SyncRequests.change(anna, muted[0], TABLE, annasMute))
        .containsEntry("deleted", true);
    assertThat(SyncRequests.change(boris, muted[1], TABLE, borisMute))
        .containsEntry("deleted", true);
  }
}
