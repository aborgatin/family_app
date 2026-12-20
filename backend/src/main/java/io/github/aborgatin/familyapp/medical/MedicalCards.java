package io.github.aborgatin.familyapp.medical;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * What other modules may read of the Medical cards a Member sees (an Assistant's reads, spec #167
 * "Tools" Medical read): their own card ({@code childId} {@code null}) and each Child's. Anything
 * else, another Member's card or a Document on it included, is {@code medical.not_found}, as in the
 * app. Deleted rows are left out. Kinds are lower-case codes ({@code illness}, {@code
 * medicine_dose}…); dates and times are as written.
 */
public interface MedicalCards {

  /**
   * The card's Illnesses (latest event first) and Conditions (in their order), each with its events
   * by date and time, and the Family's Medicines by name.
   */
  MedicalHistory history(UUID viewer, @Nullable UUID childId);

  /** The card's Documents, newest first. */
  List<DocumentSummary> documents(UUID viewer, @Nullable UUID childId);

  /**
   * A Document the viewer sees with its file, decrypted; a missing file is {@code
   * document.file_missing}.
   */
  DocumentFile document(UUID viewer, UUID documentId);

  /**
   * An Illness or Condition the viewer sees and that isn't deleted, with whose card it is on
   * (ticket #179: a Note event names only its Illness); else {@code medical.not_found} ({@code
   * params.illnessId}).
   */
  IllnessOnCard illness(UUID viewer, UUID illnessId);

  /**
   * The state of these records, each an Illness or Condition, an Illness event or a Document on a
   * card the viewer sees (ticket #180: an Assistant import's undo); ids of none of them, or on
   * another card, are left out. Deleted ones are included, marked.
   */
  List<RecordState> records(UUID viewer, Collection<UUID> ids);

  /** The tables of a Medical card's records, as the sync names them ({@link #code}). */
  enum RecordTable {
    ILLNESS,
    ILLNESS_EVENT,
    DOCUMENT;

    /** The sync's table name: {@code illness}, {@code illness_event}, {@code document}. */
    public String code() {
      return name().toLowerCase(Locale.ROOT);
    }
  }

  /**
   * A record's {@code table} ({@code illness}, {@code illness_event}, {@code document}), Version
   * and whether it is deleted; its card ({@code childId} {@code null} on the viewer's own); what it
   * is on ({@code on}: an event's Illness, a Document's event, if any; {@code null} for an
   * Illness); and what it holds that isn't deleted: an Illness's events, an event's Document,
   * nothing for a Document.
   */
  record RecordState(
      UUID id,
      RecordTable table,
      long version,
      boolean deleted,
      @Nullable UUID childId,
      @Nullable UUID on,
      List<UUID> holds) {}

  /** An Illness or Condition and its card: {@code childId} {@code null} on the viewer's own. */
  record IllnessOnCard(UUID id, @Nullable UUID childId, String name) {}

  /** A card's Illnesses and Conditions, and the Family's Medicines. */
  record MedicalHistory(
      List<IllnessOrCondition> illnesses,
      List<IllnessOrCondition> conditions,
      List<MedicineName> medicines) {}

  /** An Illness or Condition ({@code kind} {@code illness} or {@code condition}). */
  record IllnessOrCondition(
      UUID id,
      String kind,
      String name,
      @Nullable String description,
      boolean ended,
      List<Event> events) {}

  /**
   * An Illness event: {@code kind} {@code medicine_dose} (with the Medicine and {@code amount}, and
   * {@code temperature} when measured), {@code temperature} or {@code note} (with {@code title}); a
   * {@code documentId} when it carries a Document.
   */
  record Event(
      UUID id,
      String kind,
      LocalDate date,
      @Nullable LocalTime time,
      @Nullable MedicineName medicine,
      @Nullable String amount,
      @Nullable BigDecimal temperature,
      @Nullable String title,
      @Nullable String description,
      @Nullable UUID documentId) {}

  record MedicineName(UUID id, String name) {}

  /**
   * A Document's metadata: {@code type} {@code pdf}, {@code jpeg}, {@code png}, {@code heic} or
   * {@code heif}; {@code childId} {@code null} on the viewer's own card; the Illness event it
   * belongs to, if any.
   */
  record DocumentSummary(
      UUID id,
      @Nullable UUID childId,
      String title,
      LocalDate date,
      @Nullable String description,
      String type,
      String contentType,
      long size,
      @Nullable EventOf event) {}

  /** The Illness event a Document belongs to, with its Illness or Condition. */
  record EventOf(UUID id, String kind, LocalDate date, UUID illnessId, String illnessName) {}

  /** A Document and its file. */
  @SuppressWarnings("ArrayRecordComponent") // Never compared: handed on as it is.
  record DocumentFile(DocumentSummary document, byte[] bytes) {}
}
