package io.github.aborgatin.familyapp.sync;

import java.util.Map;
import java.util.UUID;

/**
 * One write another module pushes through {@link Writes}: an Outbox operation as the server builds
 * it, on {@code table} (a {@link SyncableTable#name()}), for the record {@code id}, with the fields
 * an upsert carries (none for a delete).
 */
public record Write(String table, UUID id, Operation.Type op, Map<String, Object> fields) {

  /** An upsert of these fields. */
  public static Write upsert(String table, UUID id, Map<String, Object> fields) {
    return new Write(table, id, Operation.Type.UPSERT, fields);
  }

  /**
   * A delete. In {@code mcp} only {@code undo_import} makes one (spec #167 "Limits"; {@code
   * McpHasNoOtherDeleteTest}).
   */
  public static Write delete(String table, UUID id) {
    return new Write(table, id, Operation.Type.DELETE, Map.of());
  }
}
