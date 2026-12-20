package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.mcp.oauth.AssistantsIssuer;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The web app's screens a tool's answer links to ({@code url}, spec #167 "Tools"), on the origin
 * Assistants reach the app at. The paths are the web app's routes ({@code web/src/app/routes.tsx}).
 */
@Component
class AppUrls {

  private final String origin;

  AppUrls(AssistantsIssuer issuer) {
    this.origin = issuer.url();
  }

  String child(UUID childId) {
    return origin + "/children/" + childId;
  }

  String list(UUID listId) {
    return origin + "/lists/" + listId;
  }

  String item(UUID listId, UUID itemId) {
    return list(listId) + "/items/" + itemId;
  }
}
