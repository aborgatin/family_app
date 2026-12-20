package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.medical.MedicalCards;
import io.modelcontextprotocol.spec.McpSchema;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
  private final JsonText text;

  MedicalReads(Members members, MedicalCards cards, AppUrls urls, JsonText text) {
    this.members = members;
    this.cards = cards;
    this.urls = urls;
    this.text = text;
  }

  /** {@code get_medical_history(person)}. */
  Map<String, Object> history(ToolArguments arguments) {
    UUID childId = arguments.person("person");
    MedicalCards.MedicalHistory history = cards.history(members.current().id(), childId);
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put(
        "illnesses", history.illnesses().stream().map(found -> illness(found, childId)).toList());
    answer.put(
        "conditions", history.conditions().stream().map(found -> illness(found, childId)).toList());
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
  List<McpSchema.Content> content(ToolArguments arguments) {
    UUID documentId = arguments.requiredUuid("documentId");
    List<Integer> pages = arguments.pages("pages");
    MedicalCards.DocumentFile file = cards.document(members.current().id(), documentId);
    DocumentContents.Read read = DocumentContents.of(file, pages);
    Map<String, Object> head = document(file.document());
    head.putAll(read.about());
    List<McpSchema.Content> contents = new ArrayList<>();
    contents.add(text.of(head));
    contents.addAll(read.contents());
    return contents;
  }

  private Map<String, Object> illness(
      MedicalCards.IllnessOrCondition illness, @Nullable UUID childId) {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("id", illness.id().toString());
    json.put("name", illness.name());
    json.put("description", illness.description());
    json.put("ended", illness.ended());
    json.put("events", illness.events().stream().map(MedicalReads::event).toList());
    json.put("url", urls.illness(childId, illness.id()));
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
