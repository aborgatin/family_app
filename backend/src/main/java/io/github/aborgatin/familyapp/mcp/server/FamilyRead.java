package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.family.ChildOverview;
import io.github.aborgatin.familyapp.family.Children;
import io.github.aborgatin.familyapp.family.Members;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * {@code get_family} (spec #167 "Tools"): the adults (the Members) and the Children with birthday,
 * age, Child color, Child avatar and their Child profile. Every Member sees the whole Family.
 */
@Component
class FamilyRead {

  private final Members members;
  private final Children children;
  private final AppUrls urls;

  FamilyRead(Members members, Children children, AppUrls urls) {
    this.members = members;
    this.children = children;
    this.urls = urls;
  }

  Map<String, Object> answer() {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put(
        "adults",
        members.all().stream()
            .map(member -> Map.of("id", member.id().toString(), "name", member.displayName()))
            .toList());
    answer.put("children", children.overview().stream().map(this::child).toList());
    answer.put(
        "childFields",
        children.fieldNames().entrySet().stream()
            .map(field -> Map.of("id", field.getKey().toString(), "name", field.getValue()))
            .toList());
    return answer;
  }

  private Map<String, Object> child(ChildOverview child) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", child.id().toString());
    answer.put("name", child.name());
    answer.put("birthday", child.birthday() == null ? null : child.birthday().toString());
    answer.put("age", child.age());
    answer.put("color", child.color());
    answer.put("avatar", child.avatar());
    answer.put(
        "fields",
        child.profile().stream()
            .map(
                value ->
                    Map.of(
                        "id", value.fieldId().toString(),
                        "name", value.field(),
                        "value", value.value()))
            .toList());
    answer.put("url", urls.child(child.id()));
    return answer;
  }
}
