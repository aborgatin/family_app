package io.github.aborgatin.familyapp.mcp.oauth;

import io.github.aborgatin.familyapp.family.Members;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Settings «Ассистенты» (spec #167, ticket #172), online only: the address a Member adds as a
 * connector, the signed-in Member's own connected Assistants with their last call, and «Отключить».
 */
@ConditionalOnWebApplication
@RestController
class ConnectionsController {

  private final AssistantsIssuer issuer;
  private final Connections connections;
  private final ConnectionsEnd end;
  private final Members members;

  ConnectionsController(
      AssistantsIssuer issuer, Connections connections, ConnectionsEnd end, Members members) {
    this.issuer = issuer;
    this.connections = connections;
    this.end = end;
    this.members = members;
  }

  @GetMapping("/api/assistants")
  Map<String, Object> assistants() {
    List<Map<String, Object>> connected =
        connections.of(members.current().id()).stream()
            .map(
                connection -> {
                  Map<String, Object> row = new LinkedHashMap<>();
                  row.put("assistant", connection.assistant().name());
                  row.put("lastCall", connection.lastCall());
                  return row;
                })
            .toList();
    return Map.of("address", issuer.resource(), "connections", connected);
  }

  /** «Отключить»: the Assistant loses access at once on all the Member's devices. */
  @DeleteMapping("/api/assistants/connections/{assistant}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void disconnect(@PathVariable Assistant assistant) {
    end.disconnect(members.current().id(), assistant);
  }
}
