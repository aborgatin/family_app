package io.github.aborgatin.familyapp.notifications.mute;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.links.FolderSummary;
import io.github.aborgatin.familyapp.links.FolderUnshared;
import io.github.aborgatin.familyapp.links.Links;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** The {@code folder_mute} table of the sync push and pull (spec #235, ticket #264). */
@Service
class FolderMuteService implements SyncableTable {

  private final FolderMuteRepository mutes;
  private final Links links;

  FolderMuteService(FolderMuteRepository mutes, Links links) {
    this.mutes = mutes;
    this.links = links;
  }

  @Override
  public String name() {
    return "folder_mute";
  }

  /**
   * As {@link MuteService#apply}, for a Folder: an upsert of an unknown id Mutes the Folder it
   * carries ({@code folderId} required) for the pushing Member, one they see ({@code
   * folder.not_found} otherwise, A1) and Shared ({@code folder_mute.private_folder}). A Mute never
   * changes; a delete unmutes. Delete wins, also over Muting a deleted Folder. Another Member's
   * Mute is {@code folder_mute.not_found}.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<FolderMute> existing = mutes.findById(operation.id());
    if (existing.isPresent() && !existing.get().memberId().equals(operation.memberId())) {
      throw new ApiException(
          HttpStatus.NOT_FOUND,
          "folder_mute.not_found",
          Map.of("folderMuteId", operation.id().toString()));
    }
    return Outcome.deleteWins(operation, existing, this::upsert, this::delete);
  }

  private Outcome upsert(Operation operation, Optional<FolderMute> existing) {
    if (existing.isPresent()) {
      return Outcome.APPLIED;
    }
    FieldErrors errors = new FieldErrors();
    UUID folderId = errors.requiredUuid("folderId", operation.text("folderId"));
    errors.throwIfAny();
    Optional<FolderSummary> folder = links.folder(folderId);
    if (folder.isEmpty() && links.folderDeleted(folderId)) {
      return Outcome.IGNORED;
    }
    if (folder.isEmpty() || !folder.get().seenBy().contains(operation.memberId())) {
      throw new ApiException(
          HttpStatus.NOT_FOUND, "folder.not_found", Map.of("folderId", folderId.toString()));
    }
    if (folder.get().isPrivate()) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "folder_mute.private_folder",
          Map.of("folderId", folderId.toString()));
    }
    mutes.saveAndFlush(new FolderMute(operation.id(), folderId, operation.memberId()));
    return Outcome.APPLIED;
  }

  /**
   * A Shared Folder deleted or made Private takes its Mutes, everyone's, in the push operation that
   * does it. Shared again, nobody is Muted until they Mute again.
   */
  @EventListener
  void onFolderUnshared(FolderUnshared event) {
    mutes.markDeletedOfFolder(event.folderId());
  }

  private Outcome delete(FolderMute mute) {
    mute.markDeleted();
    mutes.saveAndFlush(mute);
    return Outcome.APPLIED;
  }

  /** Only the Member's own Mutes: another Member's are left out, not even sent as tombstones. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        mutes.findByMemberIdAndVersionGreaterThan(memberId, version),
        (mute, fields) -> fields.put("folderId", mute.folderId().toString()));
  }
}
