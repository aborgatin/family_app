package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.family.Children;
import io.github.aborgatin.familyapp.family.MemberSummary;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.goals.GoalsSwitch;
import io.github.aborgatin.familyapp.mcp.oauth.Scopes;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * {@code whoami} (spec #167 "Tools"): the signed-in Member's name, today (the installation's day,
 * which defaults such as «today» use), the family's Members and Children by name, whether «Цели и
 * сферы» is on, and the Medical permissions granted to this connection ({@code read} with the
 * {@code medical} scope).
 */
@Component
class Whoami {

  /** The Medical permission of the {@code medical} scope. */
  private static final String READ = "read";

  private final Members members;
  private final Children children;
  private final GoalsSwitch goalsSwitch;
  private final Clock clock;

  Whoami(Members members, Children children, GoalsSwitch goalsSwitch, Clock clock) {
    this.members = members;
    this.children = children;
    this.goalsSwitch = goalsSwitch;
    this.clock = clock;
  }

  Map<String, Object> answer() {
    MemberSummary member = members.current();
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("member", Map.of("name", member.displayName()));
    answer.put("today", LocalDate.ofInstant(clock.instant(), ZoneId.systemDefault()).toString());
    answer.put(
        "family",
        Map.of(
            "members", members.all().stream().map(m -> named(m.displayName())).toList(),
            "children", children.names().stream().map(Whoami::named).toList()));
    answer.put("goalsEnabled", goalsSwitch.isOn(member.id()));
    answer.put(
        "medicalPermissions", ToolScopes.granted(Scopes.MEDICAL) ? List.of(READ) : List.of());
    return answer;
  }

  private static Map<String, String> named(String name) {
    return Map.of("name", name);
  }
}
