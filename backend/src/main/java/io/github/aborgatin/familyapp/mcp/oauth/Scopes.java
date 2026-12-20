package io.github.aborgatin.familyapp.mcp.oauth;

import java.util.List;

/**
 * The scopes an Assistant connection can hold (spec #167 "Auth"). {@code family} is everything
 * outside Medical cards; {@code offline_access} is only advertised, so that Claude and ChatGPT ask
 * for refresh tokens. The Medical scopes come with their tickets.
 */
public final class Scopes {

  public static final String FAMILY = "family";
  static final String OFFLINE_ACCESS = "offline_access";

  /** What the authorization server advertises and a registered client may ask for. */
  static final List<String> SUPPORTED = List.of(FAMILY, OFFLINE_ACCESS);

  /** What the protected resource advertises: the scopes its tools need. */
  static final List<String> OF_RESOURCE = List.of(FAMILY);

  private Scopes() {}

  /** The authority a token's scope becomes on the {@code /mcp} chain. */
  public static String authority(String scope) {
    return "SCOPE_" + scope;
  }
}
