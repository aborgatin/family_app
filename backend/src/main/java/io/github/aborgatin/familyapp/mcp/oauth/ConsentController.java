package io.github.aborgatin.familyapp.mcp.oauth;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.mcp.server.ToolErrors;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the consent screen {@code /oauth/consent} shows about the client asking (spec #167 "UI and
 * Copy"): its Assistant and whether it is a tool on the Member's computer. The screen then posts
 * the Member's answer to {@code /oauth2/authorize} itself.
 */
@ConditionalOnWebApplication
@RestController
class ConsentController {

  private final AssistantClients clients;

  ConsentController(AssistantClients clients) {
    this.clients = clients;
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
                        ToolErrors.ASSISTANT_CLIENT_NOT_FOUND,
                        Map.of("clientId", clientId)));
    return Map.of("assistant", client.assistant().name(), "loopback", client.loopback());
  }
}
