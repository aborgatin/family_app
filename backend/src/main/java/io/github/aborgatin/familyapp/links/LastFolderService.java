package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The {@code last_folder} table of the sync pull: a push of it is {@code sync.read_only}. */
@Service
class LastFolderService implements SyncableTable {

  private final LastFolderRepository lastFolders;

  LastFolderService(LastFolderRepository lastFolders) {
    this.lastFolders = lastFolders;
  }

  @Override
  public String name() {
    return "last_folder";
  }

  /** The Member saved a Link into this Folder themselves; called inside the push operation. */
  void savedInto(UUID folderId, UUID memberId) {
    LastFolder last =
        lastFolders.findByMemberId(memberId).orElseGet(() -> new LastFolder(memberId, folderId));
    last.folder(folderId);
    lastFolders.saveAndFlush(last);
  }

  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        lastFolders.findByMemberIdAndVersionGreaterThan(memberId, version),
        (last, fields) -> fields.put("folderId", last.folderId().toString()));
  }
}
