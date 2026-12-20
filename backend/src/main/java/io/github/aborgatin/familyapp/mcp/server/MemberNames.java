package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.family.MemberSummary;
import io.github.aborgatin.familyapp.family.Members;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Members as the read tools give them: every Member's name by id, read once per answer, and a
 * Member as {@code {id, name}}, a removed Member with a {@code null} name.
 */
@Component
class MemberNames {

  private final Members members;

  MemberNames(Members members) {
    this.members = members;
  }

  /** Every Member's name by id; a removed Member has none. */
  Map<UUID, String> all() {
    return members.all().stream()
        .collect(Collectors.toMap(MemberSummary::id, MemberSummary::displayName));
  }

  /** The Member as {@code {id, name}}, its name from {@code names} ({@link #all()}). */
  static Map<String, Object> member(UUID memberId, Map<UUID, String> names) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", memberId.toString());
    answer.put("name", names.get(memberId));
    return answer;
  }
}
