package io.github.aborgatin.familyapp.mcp.oauth;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Open Dynamic Client Registration (RFC 7591) at {@code /oauth2/register} (spec #167 "Auth"):
 * Spring Authorization Server's own needs an initial access token, which Assistants don't have.
 * Anyone may register, but only with redirect URIs from the {@link RedirectTable}; MCP Inspector's
 * only in the dev profile. Answers and errors are RFC 7591's, not the app's {@code {code}}.
 */
@ConditionalOnWebApplication
@RestController
class ClientRegistrationController {

  private static final Logger log = LoggerFactory.getLogger(ClientRegistrationController.class);
  private static final int MAX_NAME_LENGTH = 200;

  private final AssistantClients clients;
  private final RegistrationLimits limits;
  private final RedirectTable table;

  ClientRegistrationController(
      AssistantClients clients, RegistrationLimits limits, Environment environment) {
    this.clients = clients;
    this.limits = limits;
    this.table = new RedirectTable(environment.acceptsProfiles(Profiles.of("dev")));
  }

  @PostMapping(AuthorizationServerConfig.REGISTRATION_PATH)
  ResponseEntity<Map<String, Object>> register(
      @RequestBody Map<String, Object> metadata, HttpServletRequest request) {
    Optional<Duration> retryAfter = limits.attempt(request.getRemoteAddr());
    if (retryAfter.isPresent()) {
      return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
          .header(
              HttpHeaders.RETRY_AFTER, String.valueOf(Math.max(1, retryAfter.get().toSeconds())))
          .body(error("too_many_requests", "too many registrations from this address"));
    }
    String clientName = text(metadata.get("client_name"));
    List<String> redirectUris = texts(metadata.get("redirect_uris"));
    // Logged for every attempt: the manual check compares Claude Code's and Codex's real names.
    log.info(
        "Client registration: client_name=\"{}\" redirect_uris={}",
        printable(clientName),
        redirectUris == null ? "none" : printable(String.join(" ", redirectUris)));
    if (clientName != null && clientName.length() > MAX_NAME_LENGTH) {
      return ResponseEntity.badRequest()
          .body(error("invalid_client_metadata", "client_name is too long"));
    }
    // Every Assistant is a public client with PKCE (#182). Left out, the client gets "none" too:
    // the answer says so, as RFC 7591 lets the server set the metadata it registers.
    Object authMethod = metadata.get("token_endpoint_auth_method");
    if (authMethod != null && !ClientAuthenticationMethod.NONE.getValue().equals(authMethod)) {
      return ResponseEntity.badRequest()
          .body(error("invalid_client_metadata", "token_endpoint_auth_method must be none"));
    }
    RedirectTable.Decision decision;
    try {
      decision = table.decide(redirectUris, clientName);
    } catch (RedirectTable.Refused refused) {
      return ResponseEntity.badRequest().body(error(refused.error(), refused.getMessage()));
    }
    RegisteredClient client =
        clients.register(clientName == null ? "" : clientName, redirectUris, decision);
    log.info(
        "Client registered: client_id={} assistant={} loopback={}",
        client.getClientId(),
        decision.assistant(),
        decision.loopback());
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("client_id", client.getClientId());
    answer.put("client_id_issued_at", client.getClientIdIssuedAt().getEpochSecond());
    answer.put("client_name", client.getClientName());
    answer.put("redirect_uris", redirectUris);
    answer.put("grant_types", List.of("authorization_code", "refresh_token"));
    answer.put("response_types", List.of("code"));
    answer.put("token_endpoint_auth_method", ClientAuthenticationMethod.NONE.getValue());
    answer.put("scope", String.join(" ", Scopes.SUPPORTED));
    return ResponseEntity.status(HttpStatus.CREATED).body(answer);
  }

  private static Map<String, Object> error(String code, String description) {
    return Map.of("error", code, "error_description", description);
  }

  @Nullable
  private static String text(@Nullable Object value) {
    return value instanceof String text ? text : null;
  }

  @Nullable
  private static List<String> texts(@Nullable Object value) {
    if (!(value instanceof List<?> list) || list.stream().anyMatch(v -> !(v instanceof String))) {
      return null;
    }
    return list.stream().map(String.class::cast).toList();
  }

  /** Without line breaks or other control characters, so a name can't forge a log line. */
  private static String printable(@Nullable String text) {
    return text == null ? "" : text.replaceAll("\\p{Cntrl}", "?");
  }
}
