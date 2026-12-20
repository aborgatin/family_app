package io.github.aborgatin.familyapp.mcp.oauth;

import java.util.Collection;
import java.util.List;

/**
 * The scopes an Assistant connection can hold (spec #167 "Auth"). {@code family} is everything
 * outside Medical cards; {@code offline_access} is only advertised, so that Claude and ChatGPT ask
 * for refresh tokens. {@code medical} reads Medical cards (ticket #178); the Member grants it with
 * the consent screen's «Медкарты» «Чтение» switch. {@code medical_write} writes them (ticket #179),
 * with «Запись», and counts only with {@code medical} ({@link #grantable}).
 */
public final class Scopes {

  public static final String FAMILY = "family";
  public static final String MEDICAL = "medical";
  public static final String MEDICAL_WRITE = "medical_write";
  static final String OFFLINE_ACCESS = "offline_access";

  /** What the authorization server advertises and a registered client may ask for. */
  static final List<String> SUPPORTED = List.of(FAMILY, MEDICAL, MEDICAL_WRITE, OFFLINE_ACCESS);

  /** What the protected resource advertises: the scopes its tools need. */
  static final List<String> OF_RESOURCE = List.of(FAMILY, MEDICAL, MEDICAL_WRITE);

  private Scopes() {}

  /**
   * The Medical permissions a connection holds, as Settings and {@code whoami} name them: {@code
   * read} with the {@code medical} scope, {@code write} too with {@code medical_write}.
   */
  public static List<String> medicalPermissions(boolean medical, boolean medicalWrite) {
    if (!medical) {
      return List.of();
    }
    return medicalWrite ? List.of("read", "write") : List.of("read");
  }

  /**
   * Whether a token's scope counts alongside the others it has: {@code medical_write} only with
   * {@code medical}. The consent screen disables «Запись» while «Чтение» is off; a token granted it
   * alone (a consent posted otherwise) still can't write.
   */
  static boolean grantable(String scope, Collection<String> granted) {
    return !MEDICAL_WRITE.equals(scope) || granted.contains(MEDICAL);
  }

  /** The authority a token's scope becomes on the {@code /mcp} chain. */
  public static String authority(String scope) {
    return "SCOPE_" + scope;
  }
}
