package io.github.aborgatin.familyapp.mcp.oauth;

import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.keygen.Base64StringKeyGenerator;
import org.springframework.security.crypto.keygen.StringKeyGenerator;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registered clients with their Assistant (spec #167 "Auth"). Every client is public (no secret),
 * must use PKCE, asks the Member for consent, and gets opaque access tokens for an hour and refresh
 * tokens for 90 days, a new one on every use.
 */
@Component
@ConditionalOnWebApplication
class AssistantClients {

  /** A registered client as the consent screen needs it. */
  record Client(String clientId, Assistant assistant, boolean loopback) {}

  private static final TokenSettings TOKENS =
      TokenSettings.builder()
          .accessTokenFormat(OAuth2TokenFormat.REFERENCE)
          .accessTokenTimeToLive(Duration.ofHours(1))
          .refreshTokenTimeToLive(Duration.ofDays(90))
          .reuseRefreshTokens(false)
          .authorizationCodeTimeToLive(Duration.ofMinutes(5))
          .build();

  private final RegisteredClientRepository clients;
  private final JdbcTemplate jdbc;
  private final Clock clock;
  private final StringKeyGenerator clientIds =
      new Base64StringKeyGenerator(Base64.getUrlEncoder().withoutPadding(), 32);

  AssistantClients(RegisteredClientRepository clients, JdbcTemplate jdbc, Clock clock) {
    this.clients = clients;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Transactional
  RegisteredClient register(
      String clientName, List<String> redirectUris, RedirectTable.Decision decision) {
    RegisteredClient client =
        RegisteredClient.withId(UUID.randomUUID().toString())
            .clientId(clientIds.generateKey())
            .clientIdIssuedAt(clock.instant())
            .clientName(clientName)
            .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
            .redirectUris(uris -> uris.addAll(redirectUris))
            .scopes(scopes -> scopes.addAll(Scopes.SUPPORTED))
            .clientSettings(
                ClientSettings.builder()
                    .requireProofKey(true)
                    .requireAuthorizationConsent(true)
                    .build())
            .tokenSettings(TOKENS)
            .build();
    clients.save(client);
    jdbc.update(
        "INSERT INTO assistant_client (registered_client_id, assistant, loopback) VALUES (?, ?, ?)",
        client.getId(),
        decision.assistant().name(),
        decision.loopback());
    return client;
  }

  @Transactional(readOnly = true)
  Optional<Client> byClientId(String clientId) {
    return jdbc
        .query(
            """
            SELECT c.client_id, a.assistant, a.loopback
            FROM oauth2_registered_client c
            JOIN assistant_client a ON a.registered_client_id = c.id
            WHERE c.client_id = ?
            """,
            (row, i) ->
                new Client(
                    row.getString("client_id"),
                    Assistant.valueOf(row.getString("assistant")),
                    row.getBoolean("loopback")),
            clientId)
        .stream()
        .findFirst();
  }
}
