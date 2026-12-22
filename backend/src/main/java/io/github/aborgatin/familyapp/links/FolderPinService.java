package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** The {@code folder_pin} table of the sync push and pull (spec #235, ticket #262). */
@Service
class FolderPinService implements SyncableTable {

  private final FolderPinRepository pins;
  private final VisibleFolders visibleFolders;

  FolderPinService(FolderPinRepository pins, VisibleFolders visibleFolders) {
    this.pins = pins;
    this.visibleFolders = visibleFolders;
  }

  @Override
  public String name() {
    return "folder_pin";
  }

  /**
   * An upsert of an unknown id pins the Folder it names ({@code folderId} required) for the pushing
   * Member: any Folder they see ({@code folder.not_found} otherwise, A1). A Pin never changes; a
   * delete unpins. Delete wins, also over pinning a deleted Folder. Another Member's Pin is {@code
   * folder_pin.not_found}.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<FolderPin> existing = pins.findById(operation.id());
    if (existing.isPresent() && !existing.get().memberId().equals(operation.memberId())) {
      throw new ApiException(
          HttpStatus.NOT_FOUND,
          "folder_pin.not_found",
          Map.of("folderPinId", operation.id().toString()));
    }
    return Outcome.deleteWins(operation, existing, this::upsert, this::delete);
  }

  private Outcome upsert(Operation operation, Optional<FolderPin> existing) {
    if (existing.isPresent()) {
      return Outcome.APPLIED;
    }
    FieldErrors errors = new FieldErrors();
    UUID folderId = errors.requiredUuid("folderId", operation.text("folderId"));
    errors.throwIfAny();
    Folder folder = visibleFolders.find(Objects.requireNonNull(folderId), operation.memberId());
    if (folder.deleted()) {
      return Outcome.IGNORED;
    }
    pins.saveAndFlush(new FolderPin(operation.id(), folderId, operation.memberId()));
    return Outcome.APPLIED;
  }

  private Outcome delete(FolderPin pin) {
    pin.markDeleted();
    pins.saveAndFlush(pin);
    return Outcome.APPLIED;
  }

  /** Only the Member's own Pins: another Member's are left out, not even sent as tombstones. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        pins.findByMemberIdAndVersionGreaterThan(memberId, version),
        (pin, fields) -> fields.put("folderId", pin.folderId().toString()));
  }
}
