package io.github.aborgatin.familyapp.mcp.server;

import java.util.Locale;

/**
 * What a Medical write tool creates: an Illness or a Condition, or an event of one of the event
 * kinds. {@link #code} is how the tools' answers, the import's records and the log's counts name it
 * ({@code medicine_dose}); {@link #name} is the {@code kind} the sync takes ({@code
 * MEDICINE_DOSE}).
 */
enum MedicalRecordKind {
  ILLNESS,
  CONDITION,
  MEDICINE_DOSE,
  TEMPERATURE,
  NOTE;

  /** The lower-case name: {@code illness}, {@code medicine_dose}… */
  String code() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** The table its record is in. */
  String table() {
    return this == ILLNESS || this == CONDITION ? "illness" : "illness_event";
  }
}
