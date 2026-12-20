package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.InstallationTime;
import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.family.Children;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.mcp.actions.AssistantImports.ImportedRecord;
import io.github.aborgatin.familyapp.mcp.server.AssistantWrites.Target;
import io.github.aborgatin.familyapp.mcp.server.ToolArguments.DayAndTime;
import io.github.aborgatin.familyapp.medical.MedicalCards;
import io.github.aborgatin.familyapp.medical.MedicalCards.IllnessOrCondition;
import io.github.aborgatin.familyapp.medical.MedicalCards.MedicineName;
import io.github.aborgatin.familyapp.sync.SyncLock;
import io.github.aborgatin.familyapp.sync.TimeOfDay;
import io.github.aborgatin.familyapp.sync.Write;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * The Medical write tools (spec #167 "Tools" Medical write; ticket #179), scope {@code
 * medical_write}: {@code create_illness}, {@code create_condition}, {@code log_dose}, {@code
 * log_temperature} and {@code add_note}. Each call is one {@code @Transactional} method that takes
 * the {@link SyncLock} before it reads, makes one {@code sync.Writes} push as the Member through
 * the calling Assistant, and logs it ({@link AssistantWrites}). The card's rules are the app's
 * ({@code medical}'s {@code apply}); a card is the Member's own ({@code person} {@code "me"}) or a
 * Child's, another Member's is {@code medical.not_found}.
 *
 * <p>Without {@code illnessId}, a dose or Temperature joins an Illness by the app's 48-hour rule
 * ({@code illnessToJoin} in the web app's {@code illnessRules.ts}): the not-Ended Illness with the
 * latest event, when that event is at most 48 hours before now; otherwise it starts a new Illness
 * named after the event's day. With {@code importId} (an Assistant import) the Illness or Condition
 * is required and the rule doesn't apply; the records are recorded as the import's and the log has
 * one row for the whole import. {@code dryRun} runs the same checks and push, answers what would be
 * created, and rolls the transaction back: nothing is written, logged or notified.
 *
 * <p>Notifications: an import's writes send none ({@code Writes.pushQuietly}); outside one, the
 * app's rules apply as to a device's push (a dose dated more than a day back sends none).
 */
@Component
class MedicalWrites {

  /** How recent an Illness's latest event must be for a new dose or Temperature to join it. */
  static final Duration JOIN_WINDOW = Duration.ofDays(2); // 48 hours

  private final Members members;
  private final Children children;
  private final MedicalCards cards;
  private final AssistantWrites writes;
  private final SyncLock lock;
  private final AppUrls urls;
  private final Clock clock;

  MedicalWrites(
      Members members,
      Children children,
      MedicalCards cards,
      AssistantWrites writes,
      SyncLock lock,
      AppUrls urls,
      Clock clock) {
    this.members = members;
    this.children = children;
    this.cards = cards;
    this.writes = writes;
    this.lock = lock;
    this.urls = urls;
    this.clock = clock;
  }

  /** {@code create_illness(person, name, ended?, importId?, dryRun?)}. */
  @Transactional
  Map<String, Object> createIllness(ToolArguments arguments) {
    return create(arguments, false);
  }

  /** {@code create_condition(person, name, description?, importId?, dryRun?)}. */
  @Transactional
  Map<String, Object> createCondition(ToolArguments arguments) {
    return create(arguments, true);
  }

  private Map<String, Object> create(ToolArguments arguments, boolean condition) {
    UUID childId = arguments.person("person");
    String name = arguments.requiredText("name");
    String description = condition ? arguments.optionalText("description") : null;
    boolean ended = !condition && arguments.flag("ended", false);
    Call call = begin(arguments);
    cards.history(call.memberId(), childId); // the card is one the Member sees
    UUID id = UUID.randomUUID();
    MedicalRecordKind kind = condition ? MedicalRecordKind.CONDITION : MedicalRecordKind.ILLNESS;
    Map<String, Object> fields = newIllness(call.memberId(), childId, kind, name);
    if (description != null) {
      fields.put("description", description);
    }
    List<Write> toWrite = new ArrayList<>();
    toWrite.add(Write.upsert(kind.table(), id, fields));
    if (ended) {
      toWrite.add(Write.upsert(kind.table(), id, Map.of("ended", true)));
    }
    push(call, toWrite);
    String url = urls.illness(childId, id);
    if (!call.dryRun()) {
      log(
          call,
          condition ? "create_condition" : "create_illness",
          Summaries.illnessCreated(condition, name, childName(childId)),
          Target.illness(id),
          url,
          List.of(imported(kind, id)));
    }
    Map<String, Object> illness = new LinkedHashMap<>();
    illness.put("id", id.toString());
    illness.put("kind", kind.code());
    illness.put("name", name);
    illness.put("description", description);
    illness.put("ended", ended);
    return answer(call, illness, null, url);
  }

  /**
   * {@code log_dose(person, medicineId | medicineName, amount, at, temperature?, illnessId?,
   * importId?, dryRun?)}.
   */
  @Transactional
  Map<String, Object> logDose(ToolArguments arguments) {
    UUID childId = arguments.person("person");
    UUID medicineId = arguments.uuid("medicineId");
    String medicineName = arguments.optionalText("medicineName");
    if (medicineId == null && medicineName == null) {
      new FieldErrors().add("medicineId", FieldErrors.REQUIRED).throwIfAny();
    }
    String amount = arguments.requiredText("amount");
    DayAndTime at = arguments.requiredDayAndTime("at");
    Optional<Double> temperature = arguments.decimal("temperature");
    UUID illnessId = arguments.uuid("illnessId");
    Call call = begin(arguments);
    MedicalCards.MedicalHistory history = cards.history(call.memberId(), childId);
    Placed placed = place(call, history, childId, illnessId, at);
    MedicineName medicine = medicine(history.medicines(), medicineId, medicineName);
    Map<String, Object> fields = event(placed.illnessId(), MedicalRecordKind.MEDICINE_DOSE, at);
    fields.put("medicineId", medicine.id().toString());
    fields.put("amount", amount);
    temperature.ifPresent(value -> fields.put("temperature", value));
    Map<String, Object> event = eventAnswer(MedicalRecordKind.MEDICINE_DOSE, at);
    event.put("medicine", Map.of("id", medicine.id().toString(), "name", medicine.name()));
    event.put("amount", amount);
    temperature.ifPresent(value -> event.put("temperature", value));
    return logEvent(
        placed,
        fields,
        event,
        "log_dose",
        MedicalRecordKind.MEDICINE_DOSE,
        Summaries.dose(medicine.name(), amount, childName(childId)),
        null);
  }

  /** {@code log_temperature(person, value, at, illnessId?, importId?, dryRun?)}. */
  @Transactional
  Map<String, Object> logTemperature(ToolArguments arguments) {
    UUID childId = arguments.person("person");
    double value = arguments.requiredDecimal("value");
    DayAndTime at = arguments.requiredDayAndTime("at");
    UUID illnessId = arguments.uuid("illnessId");
    Call call = begin(arguments);
    Placed placed = place(call, cards.history(call.memberId(), childId), childId, illnessId, at);
    Map<String, Object> fields = event(placed.illnessId(), MedicalRecordKind.TEMPERATURE, at);
    fields.put("temperature", value);
    Map<String, Object> event = eventAnswer(MedicalRecordKind.TEMPERATURE, at);
    event.put("temperature", value);
    return logEvent(
        placed,
        fields,
        event,
        "log_temperature",
        MedicalRecordKind.TEMPERATURE,
        Summaries.temperature(BigDecimal.valueOf(value), childName(childId)),
        null);
  }

  /**
   * {@code add_note(illnessOrConditionId, date, time?, text, description?, documentId?, importId?,
   * dryRun?)}: a Note event, its {@code text} the event's title, carrying the Document {@code
   * documentId} (an upload of {@code start_upload}) when given.
   */
  @Transactional
  Map<String, Object> addNote(ToolArguments arguments) {
    UUID illnessId = arguments.requiredUuid("illnessOrConditionId");
    DayAndTime at = new DayAndTime(arguments.requiredDate("date"), arguments.time("time"));
    String text = arguments.requiredText("text");
    String description = arguments.optionalText("description");
    UUID documentId = arguments.uuid("documentId");
    Call call = begin(arguments);
    MedicalCards.IllnessOnCard illness = cards.illness(call.memberId(), illnessId);
    Placed placed = Placed.existing(call, illness.childId(), illnessId, illness.name());
    Map<String, Object> fields = event(illnessId, MedicalRecordKind.NOTE, at);
    fields.put("title", text);
    Map<String, Object> event = eventAnswer(MedicalRecordKind.NOTE, at);
    event.put("title", text);
    if (description != null) {
      fields.put("description", description);
      event.put("description", description);
    }
    if (documentId != null) {
      event.put("documentId", documentId.toString());
    }
    return logEvent(
        placed,
        fields,
        event,
        "add_note",
        MedicalRecordKind.NOTE,
        Summaries.note(text, illness.name(), childName(illness.childId())),
        documentId);
  }

  /**
   * The current Member's call, its import and dry run read from the arguments; then the lock is
   * taken, before the card is read. Every tool checks its own arguments first.
   */
  private Call begin(ToolArguments arguments) {
    Call call =
        new Call(
            members.current().id(),
            arguments.importId("importId"),
            arguments.flag("dryRun", false));
    lock.lock();
    return call;
  }

  /**
   * Where a dose or Temperature goes: the {@code illnessId} the call names, on the card of {@code
   * childId} ({@code medical.not_found} else: the sync alone would take one on any card the Member
   * sees), required with an {@code importId}; else the Illness of the 48-hour rule, or a new one.
   */
  private Placed place(
      Call call,
      MedicalCards.MedicalHistory history,
      @Nullable UUID childId,
      @Nullable UUID illnessId,
      DayAndTime at) {
    if (call.importId() != null && illnessId == null) {
      new FieldErrors().add("illnessId", FieldErrors.REQUIRED).throwIfAny();
    }
    if (illnessId != null) {
      IllnessOrCondition illness =
          Stream.concat(history.illnesses().stream(), history.conditions().stream())
              .filter(found -> found.id().equals(illnessId))
              .findFirst()
              .orElseThrow(
                  () ->
                      new ApiException(
                          HttpStatus.NOT_FOUND,
                          "medical.not_found",
                          Map.of("illnessId", illnessId.toString())));
      return Placed.existing(call, childId, illness.id(), illness.name());
    }
    Optional<IllnessOrCondition> toJoin = illnessToJoin(history.illnesses());
    if (toJoin.isPresent()) {
      return Placed.existing(call, childId, toJoin.get().id(), toJoin.get().name());
    }
    UUID id = UUID.randomUUID();
    String name = Summaries.newIllnessName(at.date());
    Write start =
        Write.upsert(
            MedicalRecordKind.ILLNESS.table(),
            id,
            newIllness(call.memberId(), childId, MedicalRecordKind.ILLNESS, name));
    return new Placed(call, childId, id, name, Optional.of(start));
  }

  /**
   * The web app's {@code illnessToJoin}: the not-Ended Illness with the latest event, if that event
   * is at or after now − 48 hours (an event without a time at 00:00).
   */
  private Optional<IllnessOrCondition> illnessToJoin(List<IllnessOrCondition> illnesses) {
    LocalDateTime since = InstallationTime.now(clock).minus(JOIN_WINDOW);
    return illnesses.stream()
        .filter(illness -> !illness.ended() && !illness.events().isEmpty())
        .max(Comparator.comparing(MedicalWrites::latestEvent))
        .filter(illness -> !latestEvent(illness).isBefore(since));
  }

  private static LocalDateTime latestEvent(IllnessOrCondition illness) {
    return illness.events().stream()
        .map(event -> event.date().atTime(Objects.requireNonNullElse(event.time(), LocalTime.MIN)))
        .max(Comparator.naturalOrder())
        .orElseThrow();
  }

  /**
   * Writes the event (and the Illness it starts), puts the Document {@code documentId}, when given,
   * on it, dated like it (as the web app dates an event's Document), logs it and answers.
   */
  private Map<String, Object> logEvent(
      Placed placed,
      Map<String, Object> fields,
      Map<String, Object> event,
      String tool,
      MedicalRecordKind kind,
      String summary,
      @Nullable UUID documentId) {
    UUID eventId = UUID.randomUUID();
    List<Write> toWrite = new ArrayList<>();
    placed.start().ifPresent(toWrite::add);
    toWrite.add(Write.upsert(kind.table(), eventId, fields));
    if (documentId != null) {
      toWrite.add(
          Write.upsert(
              MedicalRecordKind.DOCUMENT.table(),
              documentId,
              Map.of("illnessEventId", eventId.toString(), "date", fields.get("date"))));
    }
    push(placed.call(), toWrite);
    if (documentId != null && placed.call().importId() != null && !placed.call().dryRun()) {
      // The import's own write to its Document is no change since: its Version moves on with it.
      writes.importedAgain(
          placed.call().memberId(),
          placed.call().importId(),
          versioned(placed.call(), List.of(imported(MedicalRecordKind.DOCUMENT, documentId))));
    }
    String url = urls.illness(placed.childId(), placed.illnessId());
    if (!placed.call().dryRun()) {
      List<ImportedRecord> records = new ArrayList<>();
      if (placed.isNew()) {
        records.add(imported(MedicalRecordKind.ILLNESS, placed.illnessId()));
      }
      records.add(imported(kind, eventId));
      log(placed.call(), tool, summary, Target.illnessEvent(eventId), url, records);
    }
    Map<String, Object> illness = new LinkedHashMap<>();
    illness.put("id", placed.illnessId().toString());
    illness.put("name", placed.illnessName());
    illness.put("new", placed.isNew());
    Map<String, Object> eventWithId = new LinkedHashMap<>();
    eventWithId.put("id", eventId.toString());
    eventWithId.putAll(event);
    return answer(placed.call(), illness, eventWithId, url);
  }

  /**
   * The push: quiet (no Notifications) for an import; a dry run rolls the tool's transaction back
   * after it, so nothing stays and nothing is sent.
   */
  private void push(Call call, List<Write> toWrite) {
    if (call.importId() != null) {
      writes.pushQuietly(call.memberId(), toWrite);
    } else {
      writes.push(call.memberId(), toWrite);
    }
    if (call.dryRun()) {
      TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
    }
  }

  /** One log row for a write, or the import's row, updated, for a write of an import. */
  private void log(
      Call call,
      String tool,
      String summary,
      Target target,
      String url,
      List<ImportedRecord> records) {
    if (call.importId() == null) {
      writes.log(call.memberId(), tool, summary, target, url);
    } else {
      writes.logImport(
          call.memberId(),
          call.importId(),
          versioned(call, records),
          tool,
          Summaries::imported,
          url);
    }
  }

  /** The records with their Versions as this call's push left them. */
  private List<ImportedRecord> versioned(Call call, List<ImportedRecord> records) {
    Map<UUID, Long> versions = new HashMap<>();
    cards
        .records(call.memberId(), records.stream().map(ImportedRecord::id).toList())
        .forEach(state -> versions.put(state.id(), state.version()));
    return records.stream()
        .map(
            record ->
                new ImportedRecord(
                    record.table(),
                    record.id(),
                    record.kind(),
                    Objects.requireNonNull(versions.get(record.id()))))
        .toList();
  }

  /** A record of an import, its Version to be read once it is written. */
  private static ImportedRecord imported(MedicalRecordKind kind, UUID id) {
    return new ImportedRecord(kind.table(), id, kind.code(), 0);
  }

  private static Map<String, Object> answer(
      Call call, Map<String, Object> illness, @Nullable Map<String, Object> event, String url) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("dryRun", call.dryRun());
    answer.put("importId", call.importId());
    answer.put("illness", illness);
    if (event != null) {
      answer.put("event", event);
    }
    answer.put("url", url);
    return answer;
  }

  /** A new Illness's or Condition's fields: its card, kind and name. */
  private static Map<String, Object> newIllness(
      UUID memberId, @Nullable UUID childId, MedicalRecordKind kind, String name) {
    Map<String, Object> fields = new HashMap<>();
    if (childId == null) {
      fields.put("memberId", memberId.toString());
    } else {
      fields.put("childId", childId.toString());
    }
    fields.put("kind", kind.name());
    fields.put("name", name);
    return fields;
  }

  /** A new event's fields: its Illness, kind, date and time. */
  private static Map<String, Object> event(UUID illnessId, MedicalRecordKind kind, DayAndTime at) {
    Map<String, Object> fields = new HashMap<>();
    fields.put("illnessId", illnessId.toString());
    fields.put("kind", kind.name());
    fields.put("date", at.date().toString());
    if (at.time() != null) {
      fields.put("time", TimeOfDay.format(at.time()));
    }
    return fields;
  }

  private static Map<String, Object> eventAnswer(MedicalRecordKind kind, DayAndTime at) {
    Map<String, Object> event = new LinkedHashMap<>();
    event.put("kind", kind.code());
    event.put("date", at.date().toString());
    event.put("time", at.time() == null ? null : TimeOfDay.format(at.time()));
    return event;
  }

  /**
   * The Medicine a dose names: by id, or the one Medicine whose name contains {@code name}
   * (ignoring case). None or several is {@code medical.medicine_not_found} with the Family's
   * Medicines; no Medicine is ever created.
   */
  private static MedicineName medicine(
      List<MedicineName> medicines, @Nullable UUID id, @Nullable String name) {
    List<MedicineName> found;
    if (id != null) {
      found = medicines.stream().filter(medicine -> medicine.id().equals(id)).toList();
    } else {
      String wanted = Objects.requireNonNull(name).toLowerCase(Locale.ROOT);
      found =
          medicines.stream()
              .filter(medicine -> medicine.name().toLowerCase(Locale.ROOT).contains(wanted))
              .toList();
    }
    if (found.size() != 1) {
      throw new ApiException(
          HttpStatus.NOT_FOUND,
          ToolErrors.MEDICINE_NOT_FOUND,
          Map.of(
              "medicines",
              medicines.stream()
                  .map(medicine -> Map.of("id", medicine.id().toString(), "name", medicine.name()))
                  .toList()));
    }
    return found.get(0);
  }

  @Nullable
  private String childName(@Nullable UUID childId) {
    return childId == null ? null : children.name(childId).orElse(null);
  }

  /**
   * What every Medical write call carries: the Member it writes as, its import, if any, and whether
   * it is a dry run.
   */
  private record Call(UUID memberId, @Nullable String importId, boolean dryRun) {}

  /**
   * Where an event goes: the Illness, on the card of {@code childId} ({@code null}: the Member's
   * own), and the write that starts it when it is new.
   */
  private record Placed(
      Call call,
      @Nullable UUID childId,
      UUID illnessId,
      String illnessName,
      Optional<Write> start) {

    /** An Illness or Condition already on the card. */
    static Placed existing(Call call, @Nullable UUID childId, UUID illnessId, String name) {
      return new Placed(call, childId, illnessId, name, Optional.empty());
    }

    boolean isNew() {
      return start.isPresent();
    }
  }
}
