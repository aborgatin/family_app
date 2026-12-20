package io.github.aborgatin.familyapp.medical;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.family.Children;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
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
  private final DocumentFiles files;
  private final Children children;

  MedicalCardReads(
      IllnessRepository illnesses,
      IllnessEventRepository events,
      DocumentRepository documents,
      MedicineRepository medicines,
      DocumentFiles files,
      Children children) {
    this.illnesses = illnesses;
    this.events = events;
    this.documents = documents;
    this.medicines = medicines;
    this.files = files;
    this.children = children;
  }

  @Override
  public History history(UUID viewer, @Nullable UUID childId) {
    Person person = card(viewer, childId);
    List<Illness> entries =
        person.childId() == null
            ? illnesses.findByMemberIdAndDeletedFalse(viewer)
            : illnesses.findByChildIdAndDeletedFalse(person.childId());
    Map<UUID, List<IllnessEvent>> eventsOf =
        events.findByIllnessIdInAndDeletedFalse(entries.stream().map(Illness::id).toList()).stream()
            .sorted(BY_DATE_AND_TIME)
            .collect(Collectors.groupingBy(IllnessEvent::illnessId));
    Map<UUID, Medicine> medicineById =
        medicines.findAll().stream().collect(Collectors.toMap(Medicine::id, Function.identity()));
    Map<UUID, UUID> documentOf = new HashMap<>();
    cardDocuments(person).stream()
        .filter(document -> document.illnessEventId() != null)
        .forEach(document -> documentOf.put(document.illnessEventId(), document.id()));
    Function<Illness, Entry> entry =
        illness ->
            new Entry(
                illness.id(),
                code(illness.kind()),
                illness.name(),
                illness.description(),
                illness.ended(),
                eventsOf.getOrDefault(illness.id(), List.of()).stream()
                    .map(event -> event(event, medicineById, documentOf))
                    .toList());
    List<Entry> illnessEntries =
        entries.stream()
            .filter(illness -> illness.kind() == Illness.Kind.ILLNESS)
            .sorted(
                Comparator.comparing(
                        (Illness illness) -> latest(eventsOf.get(illness.id())),
                        Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(Illness::createdAt, Comparator.reverseOrder()))
            .map(entry)
            .toList();
    List<Entry> conditions =
        entries.stream()
            .filter(illness -> illness.kind() == Illness.Kind.CONDITION)
            .sorted(
                Comparator.comparing(
                        Illness::position, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(Illness::createdAt))
            .map(entry)
            .toList();
    List<MedicineName> family =
        medicineById.values().stream()
            .filter(medicine -> !medicine.deleted())
            .sorted(Comparator.comparing(Medicine::name, String.CASE_INSENSITIVE_ORDER))
            .map(medicine -> new MedicineName(medicine.id(), medicine.name()))
            .toList();
    return new History(illnessEntries, conditions, family);
  }

  @Override
  public List<DocumentSummary> documents(UUID viewer, @Nullable UUID childId) {
    return cardDocuments(card(viewer, childId)).stream()
        .sorted(
            Comparator.comparing((Document document) -> document.details().date())
                .reversed()
                .thenComparing(document -> document.details().title()))
        .map(this::summary)
        .toList();
  }

  @Override
  public DocumentFile document(UUID viewer, UUID documentId) {
    Document document =
        documents
            .findById(documentId)
            .filter(found -> !found.deleted() && found.person().visibleTo(viewer))
            .orElseThrow(() -> Person.notFound("documentId", documentId));
    byte[] bytes =
        files
            .get(documentId)
            .orElseThrow(
                () ->
                    new ApiException(
                        HttpStatus.NOT_FOUND,
                        "document.file_missing",
                        Map.of("documentId", documentId.toString())));
    return new DocumentFile(summary(document), bytes);
  }

  /** The card of {@code childId}, or the viewer's own; a Child that isn't there is not found. */
  private Person card(UUID viewer, @Nullable UUID childId) {
    if (childId == null) {
      return new Person(viewer, null);
    }
    if (!children.present(childId)) {
      throw Person.notFound("person", childId);
    }
    return new Person(null, childId);
  }

  private List<Document> cardDocuments(Person person) {
    return person.childId() == null
        ? documents.findByMemberIdAndDeletedFalse(person.memberId())
        : documents.findByChildIdAndDeletedFalse(person.childId());
  }

  private DocumentSummary summary(Document document) {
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
        eventOf(document.illnessEventId()));
  }

  @Nullable
  private EventOf eventOf(@Nullable UUID illnessEventId) {
    if (illnessEventId == null) {
      return null;
    }
    Optional<IllnessEvent> event = events.findById(illnessEventId);
    Optional<Illness> illness = event.flatMap(found -> illnesses.findById(found.illnessId()));
    if (event.isEmpty() || illness.isEmpty()) {
      return null;
    }
    IllnessEvent.Details details = event.get().details();
    return new EventOf(
        illnessEventId,
        code(details.kind()),
        details.date(),
        illness.get().id(),
        illness.get().name());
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
