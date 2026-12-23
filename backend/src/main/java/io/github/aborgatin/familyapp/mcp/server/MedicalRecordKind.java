package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.mcp.imports.AssistantImports.ImportedRecord;
import io.github.aborgatin.familyapp.medical.MedicalCards.RecordTable;
import java.util.Locale;
import java.util.UUID;

/**
 * The kind of Medical record a Medical write tool creates: an Illness or a Condition, an Illness
 * event of one of the event kinds, or a Document. {@link #code} is how the tools' answers, the
 * import's records and the log's counts name it ({@code medicine_dose}); {@link #name} is the
 * {@code kind} the sync takes ({@code MEDICINE_DOSE}).
 */
enum MedicalRecordKind {
  ILLNESS,
  CONDITION,
  MEDICINE_DOSE,
  TEMPERATURE,
  NOTE,
  /** A Document an Assistant uploaded ({@code start_upload}, ticket #180). */
  DOCUMENT;

  /** The lower-case name: {@code illness}, {@code medicine_dose}… */
  String code() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** The table its record is in, as the sync names it. */
  String table() {
    return recordTable().code();
  }

  /** The table its record is in. */
  RecordTable recordTable() {
    return switch (this) {
      case ILLNESS, CONDITION -> RecordTable.ILLNESS;
      case DOCUMENT -> RecordTable.DOCUMENT;
      case MEDICINE_DOSE, TEMPERATURE, NOTE -> RecordTable.ILLNESS_EVENT;
    };
  }

  /** A record of this kind in an Assistant import, at the Version its import left it. */
  ImportedRecord imported(UUID id, long version) {
    return new ImportedRecord(table(), id, code(), version, null);
  }
}
