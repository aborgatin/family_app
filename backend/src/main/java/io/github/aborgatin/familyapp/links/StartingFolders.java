package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.family.FirstMemberRegistered;
import io.github.aborgatin.familyapp.family.MemberJoined;
import java.time.Clock;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * The Private Folder «Моё» every Member starts with (spec #235), made in the transaction that
 * registers them. The Members already there when Links came got theirs from {@code V45__links.sql}.
 * Afterwards it is an ordinary Folder: deleted, it is never made again.
 */
@Component
class StartingFolders {

  private static final String NAME = "Моё";

  private final FolderRepository folders;
  private final Clock clock;

  StartingFolders(FolderRepository folders, Clock clock) {
    this.folders = folders;
    this.clock = clock;
  }

  @EventListener
  void onFirstMemberRegistered(FirstMemberRegistered event) {
    create(event.memberId());
  }

  @EventListener
  void onMemberJoined(MemberJoined event) {
    create(event.memberId());
  }

  private void create(UUID memberId) {
    folders.saveAndFlush(Folder.startingFor(memberId, NAME, clock.instant()));
  }
}
