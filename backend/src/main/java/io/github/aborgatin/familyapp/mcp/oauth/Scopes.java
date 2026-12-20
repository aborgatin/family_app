package io.github.aborgatin.familyapp.mcp.oauth;

import java.util.List;

/**
 * The scopes an Assistant connection can hold (spec #167 "Auth"). {@code family} is everything
 * outside Medical cards; {@code offline_access} is only advertised, so that Claude and ChatGPT ask
 * for refresh tokens. {@code medical} reads Medical cards (ticket #178); the Member grants it with
 * the consent screen's «Медкарты» «Чтение» switch.
 */
public final class Scopes {

  public static final String FAMILY = "family";
  public static final String MEDICAL = "medical";
  static final String OFFLINE_ACCESS = "offline_access";

  /** What the authorization server advertises and a registered client may ask for. */
  static final List<String> SUPPORTED = List.of(FAMILY, MEDICAL, OFFLINE_ACCESS);

  /** What the protected resource advertises: the scopes its tools need. */
  static final List<String> OF_RESOURCE = List.of(FAMILY, MEDICAL);

  private Scopes() {}

  /**
   * The Medical permissions a connection holds, as Settings and {@code whoami} name them: {@code
   * read} with the {@code medical} scope.
   */
  public static List<String> medicalPermissions(boolean medical) {
    return medical ? List.of("read") : List.of();
  }

  /** The authority a token's scope becomes on the {@code /mcp} chain. */
  public static String authority(String scope) {
    return "SCOPE_" + scope;
  }
}
