package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.family.ChildOverview;
import io.github.aborgatin.familyapp.family.Children;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.mcp.actions.AssistantActions;
import io.github.aborgatin.familyapp.mcp.oauth.CallingAssistant;
import io.github.aborgatin.familyapp.sync.SyncLock;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.sync.Writes;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code set_child_field(childId, fieldId, value)} (spec #167 "Tools" Write): a new entry of the
 * Child field's timeline (ADR-0007) through {@code sync.Writes}, checked by the field's Value type
 * as in the app. A value the same as the latest one (trimmed) writes nothing and answers {@code
 * unchanged: true}, so a retry adds no copy (spec #167 "Idempotency"). An empty value clears it.
 */
@Component
class ChildFieldWrite {

  private final Members members;
  private final Children children;
  private final Writes writes;
  private final SyncLock lock;
  private final AssistantActions actions;
  private final AppUrls urls;

  ChildFieldWrite(
      Members members,
      Children children,
      Writes writes,
      SyncLock lock,
      AssistantActions actions,
      AppUrls urls) {
    this.members = members;
    this.children = children;
    this.writes = writes;
    this.lock = lock;
    this.actions = actions;
    this.urls = urls;
  }

  @Transactional
  Map<String, Object> answer(ToolArguments arguments) {
    UUID childId = arguments.requiredUuid("childId");
    UUID fieldId = arguments.requiredUuid("fieldId");
    if (!(arguments.raw("value") instanceof String raw)) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST,
          "validation.failed",
          Map.of(
              "errors",
              List.of(
                  Map.of(
                      "field",
                      "value",
                      "code",
                      arguments.has("value") ? FieldErrors.VALUE_INVALID : FieldErrors.REQUIRED))));
    }
    String value = raw.trim();
    UUID memberId = members.current().id();
    lock.lock();
    ChildOverview child = child(childId);
    String latest = latest(child, fieldId);
    String fieldName = children.fieldNames().get(fieldId);
    if (fieldName == null) {
      throw new ApiException(
          HttpStatus.NOT_FOUND,
          "child_field.not_found",
          Map.of("childFieldId", fieldId.toString()));
    }
    boolean unchanged = value.equals(latest);
    if (!unchanged) {
      CallingAssistant assistant = CallingAssistant.current();
      writes.push(
          memberId,
          assistant.name(),
          List.of(
              Write.upsert(
                  "child_field_value",
                  UUID.randomUUID(),
                  Map.of(
                      "childId",
                      childId.toString(),
                      "childFieldId",
                      fieldId.toString(),
                      "value",
                      value))));
      latest = latest(child(childId), fieldId);
      actions.log(
          memberId,
          assistant.code(),
          "set_child_field",
          Summaries.childField(fieldName, latest, child.name()),
          "child:" + childId,
          urls.child(childId));
    }
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("child", Map.of("id", childId.toString(), "name", child.name()));
    answer.put("field", Map.of("id", fieldId.toString(), "name", fieldName));
    answer.put("value", latest);
    answer.put("unchanged", unchanged);
    answer.put("url", urls.child(childId));
    return answer;
  }

  /** The Child while they are there; {@code child.not_found} as in the app otherwise. */
  private ChildOverview child(UUID childId) {
    return children.overview().stream()
        .filter(child -> child.id().equals(childId))
        .findFirst()
        .orElseThrow(() -> Children.notFound(childId));
  }

  /** The latest value of the field in the Child's profile, empty without one. */
  private static String latest(ChildOverview child, UUID fieldId) {
    return child.profile().stream()
        .filter(value -> Objects.equals(value.fieldId(), fieldId))
        .map(ChildOverview.ProfileValue::value)
        .findFirst()
        .orElse("");
  }
}
