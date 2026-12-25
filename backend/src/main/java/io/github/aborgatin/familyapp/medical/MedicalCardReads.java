package io.github.aborgatin.familyapp.medical;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.family.Children;
import io.github.aborgatin.familyapp.family.Person;
import io.github.aborgatin.familyapp.files.EncryptedFiles;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link MedicalCards}: the cards a Member sees, read from the module's own tables, with the
 * visibility rule of {@link Person}.
 */
@Service
@Transactional(readOnly = true)
class MedicalCardReads implements MedicalCards {

  private static final Comparator<IllnessEvent> BY_DATE_AND_TIME =
      Comparator.comparing((IllnessEvent event) -> event.details().date())
          .thenComparing(
              event -> event.details().time(), Comparator.nullsFirst(Comparator.naturalOrder()));

  private final IllnessRepository illnesses;
  private final IllnessEventRepository events;
  private final DocumentRepository documents;
  private final MedicineRepository medicines;
  private final EncryptedFiles files;
  private final Children children;

  MedicalCardReads(
      IllnessRepository illnesses,
      IllnessEventRepository events,
      DocumentRepository documents,
      MedicineRepository medicines,
      EncryptedFiles files,
      Children children) {
    this.illnesses = illnesses;
    this.events = events;
    this.documents = documents;
    this.medicines = medicines;
    this.files = files;
    this.children = children;
  }

  @Override
  public List<RecordState> records(UUID viewer, Collection<UUID> ids) {
    List<RecordState> found = new ArrayList<>();
    List<Illness> ofIllnesses =
        illnesses.findByIdIn(ids).stream()
            .filter(illness -> illness.person().visibleTo(viewer))
            .toList();
    Map<UUID, List<UUID>> eventsOf =
        events
            .findByIllnessIdInAndDeletedFalse(ofIllnesses.stream().map(Illness::id).toList())
            .stream()
            .collect(
                Collectors.groupingBy(
                    IllnessEvent::illnessId,
                    Collectors.mapping(IllnessEvent::id, Collectors.toList())));
    ofIllnesses.forEach(
        illness ->
            found.add(
                new RecordState(
                    illness.id(),
                    RecordTable.ILLNESS,
                    illness.version(),
                    illness.deleted(),
                    illness.person().childId(),
                    null,
                    eventsOf.getOrDefault(illness.id(), List.of()))));
    List<IllnessEvent> ofEvents = events.findByIdIn(ids);
    Map<UUID, Illness> illnessOf =
        illnesses.findByIdIn(ofEvents.stream().map(IllnessEvent::illnessId).toList()).stream()
            .collect(Collectors.toMap(Illness::id, Function.identity()));
    for (IllnessEvent event : ofEvents) {
      Illness illness = illnessOf.get(event.illnessId());
      if (illness != null && illness.person().visibleTo(viewer)) {
        found.add(
            new RecordState(
                event.id(),
                RecordTable.ILLNESS_EVENT,
                event.version(),
                event.deleted(),
                illness.person().childId(),
                illness.id(),
                documents
                    .findByIllnessEventIdAndDeletedFalse(event.id())
                    .map(document -> List.of(document.id()))
                    .orElse(List.of())));
      }
    }
    for (UUID id : ids) {
      documents
          .findById(id)
          .filter(document -> document.person().visibleTo(viewer))
          .ifPresent(
              document ->
                  found.add(
                      new RecordState(
                          document.id(),
                          RecordTable.DOCUMENT,
                          document.version(),
                          document.deleted(),
                          document.person().childId(),
                          document.illnessEventId(),
                          List.of())));
    }
    return found;
  }

  @Override
  public MedicalHistory history(UUID viewer, @Nullable UUID childId) {
    Person person = card(viewer, childId);
    List<Illness> onCard = cardIllnesses(person);
    Map<UUID, List<IllnessEvent>> eventsOf =
        events.findByIllnessIdInAndDeletedFalse(onCard.stream().map(Illness::id).toList()).stream()
            .sorted(BY_DATE_AND_TIME)
            .collect(Collectors.groupingBy(IllnessEvent::illnessId));
    Map<UUID, Medicine> medicineById =
        medicines.findAll().stream().collect(Collectors.toMap(Medicine::id, Function.identity()));
    Map<UUID, UUID> documentOf = new HashMap<>();
    cardDocuments(person).stream()
        .filter(document -> document.illnessEventId() != null)
        .forEach(document -> documentOf.put(document.illnessEventId(), document.id()));
    Function<Illness, IllnessOrCondition> withEvents =
        illness ->
            new IllnessOrCondition(
                illness.id(),
                code(illness.kind()),
                illness.name(),
                illness.description(),
                illness.ended(),
                eventsOf.getOrDefault(illness.id(), List.of()).stream()
                    .map(event -> event(event, medicineById, documentOf))
                    .toList());
    List<IllnessOrCondition> illnessesOnCard =
        onCard.stream()
            .filter(illness -> illness.kind() == Illness.Kind.ILLNESS)
            .sorted(
                Comparator.comparing(
                        (Illness illness) -> latest(eventsOf.get(illness.id())),
                        Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(Illness::createdAt, Comparator.reverseOrder()))
            .map(withEvents)
            .toList();
    List<IllnessOrCondition> conditions =
        onCard.stream()
            .filter(illness -> illness.kind() == Illness.Kind.CONDITION)
            .sorted(
                Comparator.comparing(
                        Illness::position, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(Illness::createdAt))
            .map(withEvents)
            .toList();
    List<MedicineName> family =
        medicineById.values().stream()
            .filter(medicine -> !medicine.deleted())
            .sorted(Comparator.comparing(Medicine::name, String.CASE_INSENSITIVE_ORDER))
            .map(medicine -> new MedicineName(medicine.id(), medicine.name()))
            .toList();
    return new MedicalHistory(illnessesOnCard, conditions, family);
  }

  @Override
  public List<DocumentSummary> documents(UUID viewer, @Nullable UUID childId) {
    List<Document> onCard = cardDocuments(card(viewer, childId));
    Map<UUID, EventOf> eventsOf =
        eventsOf(onCard.stream().map(Document::illnessEventId).filter(Objects::nonNull).toList());
    return onCard.stream()
        .sorted(
            Comparator.comparing((Document document) -> document.details().date())
                .reversed()
                .thenComparing(document -> document.details().title()))
        .map(document -> summary(document, eventsOf))
        .toList();
  }

  @Override
  public DocumentFile document(UUID viewer, UUID documentId) {
    Document document =
        documents
            .findById(documentId)
            .filter(found -> !found.deleted() && found.person().visibleTo(viewer))
            .orElseThrow(() -> MedicalNotFound.of("documentId", documentId));
    byte[] bytes =
        files
            .get(Document.objectKey(documentId))
            .orElseThrow(
                () ->
                    new ApiException(
                        HttpStatus.NOT_FOUND,
                        "document.file_missing",
                        Map.of("documentId", documentId.toString())));
    List<UUID> eventIds =
        document.illnessEventId() == null ? List.of() : List.of(document.illnessEventId());
    return new DocumentFile(summary(document, eventsOf(eventIds)), bytes);
  }

  @Override
  public IllnessOnCard illness(UUID viewer, UUID illnessId) {
    Illness illness =
        illnesses
            .findById(illnessId)
            .filter(found -> !found.deleted() && found.person().visibleTo(viewer))
            .orElseThrow(() -> MedicalNotFound.of("illnessId", illnessId));
    return new IllnessOnCard(illness.id(), illness.person().childId(), illness.name());
  }

  /** The card of {@code childId}, or the viewer's own; a Child that isn't there is not found. */
  private Person card(UUID viewer, @Nullable UUID childId) {
    if (childId == null) {
      return new Person(viewer, null);
    }
    if (!children.present(childId)) {
      throw MedicalNotFound.of("person", childId);
    }
    return new Person(null, childId);
  }

  private List<Illness> cardIllnesses(Person person) {
    return person.childId() == null
        ? illnesses.findByMemberIdAndDeletedFalse(person.memberId())
        : illnesses.findByChildIdAndDeletedFalse(person.childId());
  }

  private List<Document> cardDocuments(Person person) {
    return person.childId() == null
        ? documents.findByMemberIdAndDeletedFalse(person.memberId())
        : documents.findByChildIdAndDeletedFalse(person.childId());
  }

  private static DocumentSummary summary(Document document, Map<UUID, EventOf> eventsOf) {
    Document.Details details = document.details();
    return new DocumentSummary(
        document.id(),
        document.person().childId(),
        details.title(),
        details.date(),
        details.description(),
        code(DocumentType.ofContentType(document.contentType())),
        document.contentType(),
        document.size(),
        document.illnessEventId() == null ? null : eventsOf.get(document.illnessEventId()));
  }

  /** The Illness events Documents belong to, by id, with their Illness or Condition. */
  private Map<UUID, EventOf> eventsOf(List<UUID> illnessEventIds) {
    if (illnessEventIds.isEmpty()) {
      return Map.of();
    }
    List<IllnessEvent> found = events.findByIdIn(illnessEventIds);
    Map<UUID, Illness> illnessById =
        illnesses
            .findByIdIn(found.stream().map(IllnessEvent::illnessId).distinct().toList())
            .stream()
            .collect(Collectors.toMap(Illness::id, Function.identity()));
    Map<UUID, EventOf> eventsOf = new HashMap<>();
    for (IllnessEvent event : found) {
      Illness illness = illnessById.get(event.illnessId());
      if (illness != null) {
        IllnessEvent.Details details = event.details();
        eventsOf.put(
            event.id(),
            new EventOf(
                event.id(), code(details.kind()), details.date(), illness.id(), illness.name()));
      }
    }
    return eventsOf;
  }

  private static Event event(
      IllnessEvent event, Map<UUID, Medicine> medicineById, Map<UUID, UUID> documentOf) {
    IllnessEvent.Details details = event.details();
    Medicine medicine =
        details.medicineId() == null ? null : medicineById.get(details.medicineId());
    return new Event(
        event.id(),
        code(details.kind()),
        details.date(),
        details.time(),
        medicine == null ? null : new MedicineName(medicine.id(), medicine.name()),
        details.amount(),
        details.temperature(),
        details.title(),
        details.description(),
        documentOf.get(event.id()));
  }

  /** The date and time of the latest of the events (sorted), or {@code null} for none. */
  @Nullable
  private static LocalDateTime latest(@Nullable List<IllnessEvent> sorted) {
    if (sorted == null || sorted.isEmpty()) {
      return null;
    }
    IllnessEvent.Details last = sorted.get(sorted.size() - 1).details();
    return last.date().atTime(last.time() == null ? LocalTime.MIN : last.time());
  }

  private static String code(Enum<?> value) {
    return value.name().toLowerCase(Locale.ROOT);
  }
}
