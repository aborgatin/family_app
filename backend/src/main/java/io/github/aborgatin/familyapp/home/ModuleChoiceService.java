package io.github.aborgatin.familyapp.home;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The {@code module_choice} table of the sync push and pull (ticket #234): Module choices, and Home
 * block choices (ticket #237), a block's code in the Module's place, which it doesn't tell apart.
 */
@Service
class ModuleChoiceService implements SyncableTable {

  /**
   * Far longer than any Module's id or Home block's code: only keeps a broken client from storing a
   * text.
   */
  private static final int MAX_MODULE_LENGTH = 50;

  private final ModuleChoiceRepository choices;

  ModuleChoiceService(ModuleChoiceRepository choices) {
    this.choices = choices;
  }

  @Override
  public String name() {
    return "module_choice";
  }

  /**
   * The id is the client's UUID v5 of the Module in the Member's id (sync.md). An upsert of an
   * unknown id creates the pusher's choice ({@code module} required, any code: the Modules are the
   * web app's); one of a Module the Member already has a choice for under another id is ignored. An
   * upsert of a known one sets what it carries, {@code shown} and {@code position}, each on its own
   * (Last write wins per field; the Module stays), {@code null} being "never set". Another Member's
   * is {@code module_choice.not_found}; a delete is {@code sync.read_only}.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<ModuleChoice> existing = choices.findById(operation.id());
    if (existing.isPresent() && !existing.get().memberId().equals(operation.memberId())) {
      throw new ApiException(
          HttpStatus.NOT_FOUND,
          "module_choice.not_found",
          Map.of("moduleChoiceId", operation.id().toString()));
    }
    return Outcome.deleteWins(operation, existing, this::upsert, ModuleChoiceService::delete);
  }

  private Outcome upsert(Operation operation, Optional<ModuleChoice> existing) {
    Boolean shown = operation.bool("shown");
    Double position = operation.number("position");
    ModuleChoice choice;
    if (existing.isPresent()) {
      choice = existing.get();
    } else {
      String module = requiredModule(operation);
      if (choices.existsByMemberIdAndModule(operation.memberId(), module)) {
        return Outcome.IGNORED;
      }
      choice = new ModuleChoice(operation.id(), operation.memberId(), module);
    }
    if (operation.has("shown")) {
      choice.show(shown);
    }
    if (operation.has("position")) {
      choice.moveTo(position);
    }
    choices.saveAndFlush(choice);
    return Outcome.APPLIED;
  }

  private static String requiredModule(Operation operation) {
    String module = operation.trimmedText("module");
    if (module == null) {
      throw FieldErrors.of("module", FieldErrors.REQUIRED);
    }
    if (module.length() > MAX_MODULE_LENGTH) {
      throw FieldErrors.of("module", FieldErrors.TOO_LONG);
    }
    return module;
  }

  /** The app never deletes a choice: it sets it again. */
  private static Outcome delete(ModuleChoice choice) {
    throw new ApiException(HttpStatus.BAD_REQUEST, "sync.read_only");
  }

  /** Only the Member's own choices: another Member's are left out, not even as tombstones. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        choices.findByVersionGreaterThan(version).stream()
            .filter(choice -> choice.memberId().equals(memberId))
            .toList(),
        (choice, fields) -> {
          fields.put("module", choice.module());
          fields.put("shown", choice.shown());
          fields.put("position", choice.position());
        });
  }
}
