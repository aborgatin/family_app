package io.github.aborgatin.familyapp.mcp.oauth;

import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.mcp.actions.AssistantActions;
import io.github.aborgatin.familyapp.mcp.oauth.Connections.Connection;
import java.util.List;
import java.util.UUID;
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
  private final AssistantActions actions;

  ConnectionsController(
      AssistantsIssuer issuer,
      Connections connections,
      ConnectionsEnd end,
      Members members,
      AssistantActions actions) {
    this.issuer = issuer;
    this.connections = connections;
    this.end = end;
    this.members = members;
    this.actions = actions;
  }

  /**
   * The section: the address to add as a connector, the Member's connected Assistants, and whether
   * their Assistant actions log has a row («Действия ассистентов ›»).
   */
  record Overview(String address, List<Connection> connections, boolean hasActions) {}

  @GetMapping("/api/assistants")
  Overview assistants() {
    UUID memberId = members.current().id();
    return new Overview(issuer.resource(), connections.of(memberId), actions.hasRows(memberId));
  }

  /** «Отключить»: the Assistant loses access at once on all the Member's devices. */
  @DeleteMapping("/api/assistants/connections/{assistant}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void disconnect(@PathVariable Assistant assistant) {
    end.disconnect(members.current().id(), assistant);
  }
}
