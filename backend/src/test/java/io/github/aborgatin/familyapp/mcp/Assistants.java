package io.github.aborgatin.familyapp.mcp;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * What an Assistant does against the app's OAuth server, for the {@code mcp} tests: register, send
 * the Member's browser to authorize, answer the consent screen as the web app does, exchange the
 * code and refresh.
 */
final class Assistants {

  static final String CLAUDE_AI = "https://claude.ai/api/mcp/auth_callback";
  static final String RESOURCE = "https://localhost/mcp";
  static final String ISSUER = "https://localhost";

  private static final SecureRandom random = new SecureRandom();

  private Assistants() {}

  /** Registers a client with one redirect URI and returns its {@code client_id}. */
  static String register(MockMvc mvc, String name, String redirect) throws Exception {
    return clientId(
        new Browser(mvc)
            .postJson("/oauth2/register", ClientRegistrationTest.registration(name, redirect))
            .andExpect(status().isCreated()));
  }

  static String clientId(ResultActions registered) throws Exception {
    return JsonPath.read(registered.andReturn().getResponse().getContentAsString(), "$.client_id");
  }

  /** A PKCE verifier and its S256 challenge. */
  record Pkce(String verifier, String challenge) {
    static Pkce create() throws Exception {
      byte[] bytes = new byte[32];
      random.nextBytes(bytes);
      String verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
      byte[] hash =
          MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
      return new Pkce(verifier, Base64.getUrlEncoder().withoutPadding().encodeToString(hash));
    }
  }

  /** One connection attempt of a client: what it sends to authorize, and later to the token. */
  record Attempt(String clientId, String redirectUri, Pkce pkce, String scope, String resource) {

    static Attempt of(String clientId, String redirectUri) throws Exception {
      return new Attempt(clientId, redirectUri, Pkce.create(), "family offline_access", RESOURCE);
    }

    /** The same attempt asking for these scopes (space-separated). */
    Attempt asking(String otherScope) {
      return new Attempt(clientId, redirectUri, pkce, otherScope, resource);
    }

    Attempt forResource(String otherResource) {
      return new Attempt(clientId, redirectUri, pkce, scope, otherResource);
    }

    /** The authorize URL the Assistant opens in the Member's browser. */
    URI authorizeUrl(String state) {
      return UriComponentsBuilder.fromPath("/oauth2/authorize")
          .queryParam("response_type", "code")
          .queryParam("client_id", clientId)
          .queryParam("redirect_uri", redirectUri)
          .queryParam("scope", scope)
          .queryParam("state", state)
          .queryParam("code_challenge", pkce.challenge())
          .queryParam("code_challenge_method", "S256")
          .queryParam("resource", resource)
          .encode()
          .build()
          .toUri();
    }

    /** The code exchange (form fields of {@code POST /oauth2/token}). */
    Map<String, List<String>> exchange(String code) {
      Map<String, List<String>> form = new LinkedHashMap<>();
      form.put("grant_type", List.of("authorization_code"));
      form.put("code", List.of(code));
      form.put("redirect_uri", List.of(redirectUri));
      form.put("client_id", List.of(clientId));
      form.put("code_verifier", List.of(pkce.verifier()));
      form.put("resource", List.of(resource));
      return form;
    }

    Map<String, List<String>> refresh(String refreshToken) {
      return Map.of(
          "grant_type", List.of("refresh_token"),
          "refresh_token", List.of(refreshToken),
          "client_id", List.of(clientId),
          "resource", List.of(resource));
    }
  }

  /** The consent screen's answer: allow the given scopes, or none to cancel. */
  static ResultActions consent(Browser member, String consentUrl, String... scopes)
      throws Exception {
    Map<String, List<String>> query = query(consentUrl);
    Map<String, List<String>> form = new LinkedHashMap<>();
    form.put("client_id", query.get("client_id"));
    form.put("state", query.get("state"));
    if (scopes.length > 0) {
      form.put("scope", List.of(scopes));
    }
    return member.postForm("/oauth2/authorize", form);
  }

  /** A full connection by a Member logged in on {@code member}: the tokens' JSON. */
  static Tokens connect(MockMvc mvc, Browser member, Attempt attempt) throws Exception {
    return connect(mvc, member, attempt, "family", "offline_access");
  }

  /** A full connection whose consent screen allows {@code granted}. */
  static Tokens connect(MockMvc mvc, Browser member, Attempt attempt, String... granted)
      throws Exception {
    String consentUrl = redirect(member.get(attempt.authorizeUrl("s1")));
    String callback = redirect(consent(member, consentUrl, granted));
    return exchange(mvc, attempt, query(callback).get("code").get(0));
  }

  static Tokens exchange(MockMvc mvc, Attempt attempt, String code) throws Exception {
    String body =
        new Browser(mvc)
            .postForm("/oauth2/token", attempt.exchange(code))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return new Tokens(
        JsonPath.read(body, "$.access_token"), JsonPath.read(body, "$.refresh_token"));
  }

  record Tokens(String accessToken, String refreshToken) {}

  static String redirect(ResultActions result) throws Exception {
    return result
        .andExpect(status().is3xxRedirection())
        .andReturn()
        .getResponse()
        .getRedirectedUrl();
  }

  /** The decoded query parameters of a URL. */
  static Map<String, List<String>> query(String url) {
    Map<String, List<String>> decoded = new LinkedHashMap<>();
    UriComponentsBuilder.fromUri(URI.create(url))
        .build()
        .getQueryParams()
        .forEach(
            (name, values) ->
                decoded.put(
                    name,
                    values.stream()
                        .map(
                            value ->
                                value == null
                                    ? ""
                                    : java.net.URLDecoder.decode(value, StandardCharsets.UTF_8))
                        .toList()));
    return decoded;
  }
}
