package io.github.aborgatin.familyapp.mcp.oauth;

import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;

/**
 * Registered clients that may ask for every scope the server supports ({@link Scopes#SUPPORTED}),
 * whatever was stored when they registered: the consent screen is what grants a scope. A client
 * registered before a scope existed (claude.ai before {@code medical}) can ask for it without the
 * Member deleting and re-adding the connector.
 */
final class AnyScopeClients implements RegisteredClientRepository {

  private final RegisteredClientRepository stored;

  AnyScopeClients(RegisteredClientRepository stored) {
    this.stored = stored;
  }

  @Override
  public void save(RegisteredClient client) {
    stored.save(client);
  }

  @Override
  public RegisteredClient findById(String id) {
    return withSupportedScopes(stored.findById(id));
  }

  @Override
  public RegisteredClient findByClientId(String clientId) {
    return withSupportedScopes(stored.findByClientId(clientId));
  }

  private static RegisteredClient withSupportedScopes(RegisteredClient client) {
    if (client == null) {
      return null;
    }
    return RegisteredClient.from(client)
        .scopes(
            scopes -> {
              scopes.clear();
              scopes.addAll(Scopes.SUPPORTED);
            })
        .build();
  }
}
