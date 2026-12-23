package io.github.aborgatin.familyapp.recipes;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * The {@code usually_at_home} table of the sync push and pull (spec #218, ticket #255): what «В
 * покупки» leaves out, taught by either Member's choices there.
 */
@Service
class UsuallyAtHomeService implements SyncableTable {

  private final UsuallyAtHomeRepository rows;

  UsuallyAtHomeService(UsuallyAtHomeRepository rows) {
    this.rows = rows;
  }

  @Override
  public String name() {
    return "usually_at_home";
  }

  /**
   * An upsert of an unknown id needs {@code name} and {@code atHome}; one of a known id sets {@code
   * atHome} (Last write wins). The id is the name's own ({@link UsuallyAtHome#idOf}), so there is
   * one row per name whoever writes it first; a {@code name} that isn't the id's is {@code
   * value.invalid}. A delete is {@code sync.read_only}.
   */
  @Override
  public Outcome apply(Operation operation) {
    return Outcome.deleteWins(
        operation, rows.findById(operation.id()), this::upsert, UsuallyAtHomeService::delete);
  }

  private Outcome upsert(Operation operation, Optional<UsuallyAtHome> existing) {
    FieldErrors errors = new FieldErrors();
    boolean creates = existing.isEmpty();
    String name = (creates || operation.has("name")) ? name(operation, errors) : null;
    Boolean atHome =
        (creates || operation.has("atHome"))
            ? errors.requiredBoolean("atHome", operation.fields().get("atHome"))
            : null;
    errors.throwIfAny();
    UsuallyAtHome row = existing.orElseGet(() -> new UsuallyAtHome(name, atHome));
    if (atHome != null) {
      row.set(atHome);
    }
    rows.saveAndFlush(row);
    return Outcome.APPLIED;
  }

  @Nullable
  private static String name(Operation operation, FieldErrors errors) {
    String name = operation.trimmedText("name");
    if (name == null) {
      errors.add("name", FieldErrors.REQUIRED);
    } else if (!FieldErrors.fits(name, RecipeFields.INGREDIENT_NAME_MAX)) {
      errors.add("name", FieldErrors.TOO_LONG);
    } else if (!UsuallyAtHome.idOf(name).equals(operation.id())) {
      errors.add("name", FieldErrors.VALUE_INVALID);
    }
    return name;
  }

  /** The app never deletes a row: it sets it again. */
  private static Outcome delete(UsuallyAtHome row) {
    throw new ApiException(HttpStatus.BAD_REQUEST, "sync.read_only");
  }

  /** Every row, to every Member. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        rows.findByVersionGreaterThan(version),
        (row, fields) -> {
          fields.put("name", row.name());
          fields.put("atHome", row.atHome());
        });
  }
}
