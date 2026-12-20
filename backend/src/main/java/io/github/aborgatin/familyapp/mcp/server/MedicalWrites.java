package io.github.aborgatin.familyapp.mcp.server;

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
import java.time.ZoneId;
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
 * <p>Notifications: an import's writes send none, nor does a dose dated more than a day back.
 */
@Component
class MedicalWrites {

  /** How recent an Illness's latest event must be for a new dose or Temperature to join it. */
  static final Duration JOIN_WINDOW = Duration.ofDays(2); // 48 hours

  /** A dose dated further back than this sends no Notification. */
  static final Duration NOTIFY_WINDOW = Duration.ofDays(1);

  private static final String ILLNESS = "illness";
  private static final String CONDITION = "condition";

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
    Call call = Call.of(arguments);
    UUID memberId = members.current().id();
    lock.lock();
    cards.history(memberId, childId); // the card is one the Member sees
    UUID id = UUID.randomUUID();
    Map<String, Object> fields = newIllness(memberId, childId, condition, name);
    if (description != null) {
      fields.put("description", description);
    }
    List<Write> toWrite = new ArrayList<>();
    toWrite.add(Write.upsert("illness", id, fields));
    if (ended) {
      toWrite.add(Write.upsert("illness", id, Map.of("ended", true)));
    }
    push(memberId, call, toWrite, true);
    String kind = condition ? CONDITION : ILLNESS;
    String url = urls.illness(childId, id);
    if (!call.dryRun()) {
      log(
          memberId,
          call,
          condition ? "create_condition" : "create_illness",
          Summaries.illnessCreated(condition, name, childName(childId)),
          Target.illness(id),
          url,
          List.of(new ImportedRecord("illness", id, kind)));
    }
    Map<String, Object> illness = new LinkedHashMap<>();
    illness.put("id", id.toString());
    illness.put("kind", kind);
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
    Placed placed = place(arguments, childId);
    MedicineName medicine =
        medicine(Objects.requireNonNull(placed.history()).medicines(), medicineId, medicineName);
    Map<String, Object> fields = event(placed.illnessId(), "MEDICINE_DOSE", at);
    fields.put("medicineId", medicine.id().toString());
    fields.put("amount", amount);
    temperature.ifPresent(value -> fields.put("temperature", value));
    Map<String, Object> event = eventAnswer("medicine_dose", at);
    event.put("medicine", Map.of("id", medicine.id().toString(), "name", medicine.name()));
    event.put("amount", amount);
    temperature.ifPresent(value -> event.put("temperature", value));
    boolean notifies = !olderThan(at, NOTIFY_WINDOW);
    return logEvent(
        placed,
        fields,
        event,
        "log_dose",
        "medicine_dose",
        notifies,
        Summaries.dose(medicine.name(), amount, childName(childId)));
  }

  /** {@code log_temperature(person, value, at, illnessId?, importId?, dryRun?)}. */
  @Transactional
  Map<String, Object> logTemperature(ToolArguments arguments) {
    UUID childId = arguments.person("person");
    double value = arguments.requiredDecimal("value");
    DayAndTime at = arguments.requiredDayAndTime("at");
    Placed placed = place(arguments, childId);
    Map<String, Object> fields = event(placed.illnessId(), "TEMPERATURE", at);
    fields.put("temperature", value);
    Map<String, Object> event = eventAnswer("temperature", at);
    event.put("temperature", value);
    return logEvent(
        placed,
        fields,
        event,
        "log_temperature",
        "temperature",
        true,
        Summaries.temperature(BigDecimal.valueOf(value), childName(childId)));
  }

  /**
   * {@code add_note(illnessOrConditionId, date, time?, text, description?, importId?, dryRun?)}: a
   * Note event, its {@code text} the event's title.
   */
  @Transactional
  Map<String, Object> addNote(ToolArguments arguments) {
    UUID illnessId = arguments.requiredUuid("illnessOrConditionId");
    DayAndTime at = new DayAndTime(arguments.requiredDate("date"), arguments.time("time"));
    String text = arguments.requiredText("text");
    String description = arguments.optionalText("description");
    Call call = Call.of(arguments);
    UUID memberId = members.current().id();
    lock.lock();
    MedicalCards.IllnessOnCard illness = cards.illness(memberId, illnessId);
    Placed placed =
        new Placed(
            memberId, illness.childId(), call, null, illnessId, illness.name(), false, List.of());
    Map<String, Object> fields = event(illnessId, "NOTE", at);
    fields.put("title", text);
    Map<String, Object> event = eventAnswer("note", at);
    event.put("title", text);
    if (description != null) {
      fields.put("description", description);
      event.put("description", description);
    }
    return logEvent(
        placed,
        fields,
        event,
        "add_note",
        "note",
        true,
        Summaries.note(text, illness.name(), childName(illness.childId())));
  }

  /**
   * Where a dose or Temperature goes: the {@code illnessId} the call names, on the card of {@code
   * person} ({@code medical.not_found} else), required with an {@code importId}; else the Illness
   * of the 48-hour rule, or a new one.
   */
  private Placed place(ToolArguments arguments, @Nullable UUID childId) {
    UUID illnessId = arguments.uuid("illnessId");
    Call call = Call.of(arguments);
    if (call.importId() != null && illnessId == null) {
      new FieldErrors().add("illnessId", FieldErrors.REQUIRED).throwIfAny();
    }
    DayAndTime at = arguments.requiredDayAndTime("at");
    UUID memberId = members.current().id();
    lock.lock();
    MedicalCards.MedicalHistory history = cards.history(memberId, childId);
    List<IllnessOrCondition> onCard =
        Stream.concat(history.illnesses().stream(), history.conditions().stream()).toList();
    if (illnessId != null) {
      UUID named = illnessId;
      IllnessOrCondition illness =
          onCard.stream()
              .filter(found -> found.id().equals(named))
              .findFirst()
              .orElseThrow(
                  () ->
                      new ApiException(
                          HttpStatus.NOT_FOUND,
                          "medical.not_found",
                          Map.of("illnessId", named.toString())));
      return new Placed(
          memberId, childId, call, history, illness.id(), illness.name(), false, List.of());
    }
    Optional<IllnessOrCondition> toJoin = illnessToJoin(history.illnesses());
    if (toJoin.isPresent()) {
      return new Placed(
          memberId,
          childId,
          call,
          history,
          toJoin.get().id(),
          toJoin.get().name(),
          false,
          List.of());
    }
    UUID id = UUID.randomUUID();
    String name = Summaries.newIllnessName(at.date());
    return new Placed(
        memberId,
        childId,
        call,
        history,
        id,
        name,
        true,
        List.of(Write.upsert("illness", id, newIllness(memberId, childId, false, name))));
  }

  /**
   * The web app's {@code illnessToJoin}: the not-Ended Illness with the latest event, if that event
   * is at or after now − 48 hours (an event without a time at 00:00).
   */
  private Optional<IllnessOrCondition> illnessToJoin(List<IllnessOrCondition> illnesses) {
    LocalDateTime since = now().minus(JOIN_WINDOW);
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
   * Whether the event is dated further back than {@code window}: its time, or the end of its day
   * without one (a dose of «today» or «yesterday» written without a time is not old).
   */
  private boolean olderThan(DayAndTime at, Duration window) {
    LocalDateTime moment = at.date().atTime(at.time() == null ? LocalTime.MAX : at.time());
    return moment.isBefore(now().minus(window));
  }

  private LocalDateTime now() {
    return LocalDateTime.ofInstant(clock.instant(), ZoneId.systemDefault());
  }

  /** Writes the event (and the Illness it starts), logs it and answers. */
  private Map<String, Object> logEvent(
      Placed placed,
      Map<String, Object> fields,
      Map<String, Object> event,
      String tool,
      String kind,
      boolean notifies,
      String summary) {
    UUID eventId = UUID.randomUUID();
    List<Write> toWrite = new ArrayList<>(placed.illnessWrites());
    toWrite.add(Write.upsert("illness_event", eventId, fields));
    push(placed.memberId(), placed.call(), toWrite, notifies);
    String url = urls.illness(placed.childId(), placed.illnessId());
    if (!placed.call().dryRun()) {
      List<ImportedRecord> records = new ArrayList<>();
      if (placed.isNew()) {
        records.add(new ImportedRecord("illness", placed.illnessId(), ILLNESS));
      }
      records.add(new ImportedRecord("illness_event", eventId, kind));
      log(
          placed.memberId(),
          placed.call(),
          tool,
          summary,
          Target.illnessEvent(eventId),
          url,
          records);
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
   * The push: quiet (no Notifications) for an import, or when {@code notifies} is false; a dry run
   * rolls the tool's transaction back after it, so nothing stays and nothing is sent.
   */
  private void push(UUID memberId, Call call, List<Write> toWrite, boolean notifies) {
    if (call.importId() != null || !notifies || call.dryRun()) {
      writes.pushQuietly(memberId, toWrite);
    } else {
      writes.push(memberId, toWrite);
    }
    if (call.dryRun()) {
      TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
    }
  }

  /** One log row for a write, or the import's row, updated, for a write of an import. */
  private void log(
      UUID memberId,
      Call call,
      String tool,
      String summary,
      Target target,
      String url,
      List<ImportedRecord> records) {
    if (call.importId() == null) {
      writes.log(memberId, tool, summary, target, url);
    } else {
      writes.logImport(memberId, call.importId(), records, tool, Summaries::imported, url);
    }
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
      UUID memberId, @Nullable UUID childId, boolean condition, String name) {
    Map<String, Object> fields = new HashMap<>();
    if (childId == null) {
      fields.put("memberId", memberId.toString());
    } else {
      fields.put("childId", childId.toString());
    }
    fields.put("kind", condition ? "CONDITION" : "ILLNESS");
    fields.put("name", name);
    return fields;
  }

  /** A new event's fields: its Illness, kind, date and time. */
  private static Map<String, Object> event(UUID illnessId, String kind, DayAndTime at) {
    Map<String, Object> fields = new HashMap<>();
    fields.put("illnessId", illnessId.toString());
    fields.put("kind", kind);
    fields.put("date", at.date().toString());
    if (at.time() != null) {
      fields.put("time", TimeOfDay.format(at.time()));
    }
    return fields;
  }

  private static Map<String, Object> eventAnswer(String kind, DayAndTime at) {
    Map<String, Object> event = new LinkedHashMap<>();
    event.put("kind", kind);
    event.put("date", at.date().toString());
    event.put("time", at.time() == null ? null : TimeOfDay.format(at.time()));
    return event;
  }

  /**
   * The Medicine a dose names: by id, or the one Medicine whose name contains {@code name}
   * (ignoring case). None or several is
   * {@code medical.medicine_not_found} with the Family's Medicines; no Medicine is ever created.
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

  /** What every Medical write call carries: its import, if any, and whether it is a dry run. */
  private record Call(@Nullable String importId, boolean dryRun) {
    static Call of(ToolArguments arguments) {
      return new Call(arguments.importId("importId"), arguments.flag("dryRun", false));
    }
  }

  /**
   * Where an event goes: the Illness (and the writes that start it, when {@code isNew}), on the
   * card of {@code childId} ({@code null}: the Member's own).
   */
  private record Placed(
      UUID memberId,
      @Nullable UUID childId,
      Call call,
      @Nullable MedicalCards.MedicalHistory history,
      UUID illnessId,
      String illnessName,
      boolean isNew,
      List<Write> illnessWrites) {}
}
