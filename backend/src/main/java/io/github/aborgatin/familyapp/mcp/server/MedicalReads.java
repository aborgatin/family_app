package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.medical.MedicalCards;
import io.modelcontextprotocol.spec.McpSchema;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The Medical read tools (spec #167 "Tools" Medical read; ticket #178), scope {@code medical}, on
 * {@code medical.MedicalCards}: {@code get_medical_history(person)}, {@code list_documents(person)}
 * and {@code get_document(documentId, pages?)}. {@code person} is {@code "me"} or a Child's id;
 * another Member's card is {@code medical.not_found}, as in the app. Kinds are lower-case codes;
 * dates {@code YYYY-MM-DD}, times {@code HH:mm}; optional fields an event doesn't have are left
 * out.
 */
@Component
class MedicalReads {

  private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

  private final Members members;
  private final MedicalCards cards;
  private final AppUrls urls;

  MedicalReads(Members members, MedicalCards cards, AppUrls urls) {
    this.members = members;
    this.cards = cards;
    this.urls = urls;
  }

  /** {@code get_medical_history(person)}. */
  Map<String, Object> history(ToolArguments arguments) {
    UUID childId = arguments.person("person");
    MedicalCards.History history = cards.history(members.current().id(), childId);
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put(
        "illnesses", history.illnesses().stream().map(entry -> entry(entry, childId)).toList());
    answer.put(
        "conditions", history.conditions().stream().map(entry -> entry(entry, childId)).toList());
    answer.put("medicines", history.medicines().stream().map(MedicalReads::medicine).toList());
    answer.put("url", urls.medicalCard(childId));
    return answer;
  }

  /** {@code list_documents(person)}. */
  Map<String, Object> documents(ToolArguments arguments) {
    UUID childId = arguments.person("person");
    return Map.of(
        "documents",
        cards.documents(members.current().id(), childId).stream().map(this::document).toList(),
        "url",
        urls.documents(childId));
  }

  /** {@code get_document(documentId, pages?)}: the Document's JSON, then its content. */
  McpSchema.CallToolResult content(ToolArguments arguments) {
    UUID documentId = arguments.requiredUuid("documentId");
    MedicalCards.DocumentFile file = cards.document(members.current().id(), documentId);
    return McpSchema.CallToolResult.builder()
        .content(
            DocumentContents.of(
                file.document().type(),
                file.bytes(),
                arguments.pages("pages", DocumentContents.MAX_PAGES),
                document(file.document())))
        .build();
  }

  private Map<String, Object> entry(MedicalCards.Entry entry, @Nullable UUID childId) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("id", entry.id().toString());
    json.put("name", entry.name());
    json.put("description", entry.description());
    json.put("ended", entry.ended());
    json.put("events", entry.events().stream().map(MedicalReads::event).toList());
    json.put("url", urls.illness(childId, entry.id()));
    return json;
  }

  private static Map<String, Object> event(MedicalCards.Event event) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("id", event.id().toString());
    json.put("kind", event.kind());
    json.put("date", event.date().toString());
    json.put("time", event.time() == null ? null : event.time().format(HH_MM));
    if (event.medicine() != null) {
      json.put("medicine", medicine(event.medicine()));
    }
    putIfPresent(json, "amount", event.amount());
    putIfPresent(json, "temperature", event.temperature());
    putIfPresent(json, "title", event.title());
    putIfPresent(json, "description", event.description());
    putIfPresent(json, "documentId", event.documentId());
    return json;
  }

  private Map<String, Object> document(MedicalCards.DocumentSummary document) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("id", document.id().toString());
    json.put("title", document.title());
    json.put("date", document.date().toString());
    json.put("description", document.description());
    json.put("type", document.type());
    json.put("size", document.size());
    MedicalCards.EventOf event = document.event();
    if (event == null) {
      json.put("event", null);
    } else {
      Map<String, Object> of = new LinkedHashMap<>();
      of.put("id", event.id().toString());
      of.put("kind", event.kind());
      of.put("date", event.date().toString());
      of.put("illness", Map.of("id", event.illnessId().toString(), "name", event.illnessName()));
      json.put("event", of);
    }
    json.put("url", urls.document(document.childId(), document.id()));
    return json;
  }

  private static Map<String, Object> medicine(MedicalCards.MedicineName medicine) {
    return Map.of("id", medicine.id().toString(), "name", medicine.name());
  }

  private static void putIfPresent(Map<String, Object> json, String name, @Nullable Object value) {
    if (value != null) {
      json.put(name, value instanceof UUID id ? id.toString() : value);
    }
  }
}
