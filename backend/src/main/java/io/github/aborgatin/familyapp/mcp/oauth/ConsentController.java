package io.github.aborgatin.familyapp.mcp.oauth;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.family.MemberSummary;
import io.github.aborgatin.familyapp.family.Members;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the consent screen {@code /oauth/consent} shows about the client asking (spec #167 "UI and
 * Copy"): its Assistant, whether it is a tool on the Member's computer, and the other Members by
 * name, whose Medical cards the Assistant won't see (the «Медкарты» footer). The screen then posts
 * the Member's answer to {@code /oauth2/authorize} itself.
 */
@ConditionalOnWebApplication
@RestController
class ConsentController {

  private final AssistantClients clients;
  private final Members members;

  ConsentController(AssistantClients clients, Members members) {
    this.clients = clients;
    this.members = members;
  }

  @GetMapping("/api/assistants/clients/{clientId}")
  Map<String, Object> client(@PathVariable String clientId) {
    AssistantClients.Client client =
        clients
            .byClientId(clientId)
            .orElseThrow(
                () ->
                    new ApiException(
                        HttpStatus.NOT_FOUND,
                        "assistant_client.not_found",
                        Map.of("clientId", clientId)));
    UUID me = members.current().id();
    return Map.of(
        "assistant",
        client.assistant().name(),
        "loopback",
        client.loopback(),
        "otherMembers",
        members.all().stream()
            .filter(member -> !member.id().equals(me))
            .map(MemberSummary::displayName)
            .toList());
  }
}
