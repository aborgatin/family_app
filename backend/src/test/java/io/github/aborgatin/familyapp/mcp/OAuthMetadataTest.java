package io.github.aborgatin.familyapp.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/**
 * What an Assistant discovers before it connects (spec #167 "Auth"; ticket #171): the authorization
 * server's metadata (RFC 8414) and the protected resource's (RFC 9728). The issuer is {@code
 * https://<DOMAIN>}, {@code localhost} in tests.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class OAuthMetadataTest {

  @Autowired MockMvc mvc;

  @Test
  void theAuthorizationServerAdvertisesOnlyWhatTheAppSupports() throws Exception {
    String body =
        new Browser(mvc)
            .get("/.well-known/oauth-authorization-server")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.issuer").value("https://localhost"))
            .andExpect(
                jsonPath("$.authorization_endpoint").value("https://localhost/oauth2/authorize"))
            .andExpect(jsonPath("$.token_endpoint").value("https://localhost/oauth2/token"))
            .andExpect(
                jsonPath("$.registration_endpoint").value("https://localhost/oauth2/register"))
            .andExpect(jsonPath("$.revocation_endpoint").value("https://localhost/oauth2/revoke"))
            .andExpect(jsonPath("$.code_challenge_methods_supported", contains("S256")))
            .andExpect(jsonPath("$.authorization_response_iss_parameter_supported").value(true))
            .andExpect(
                jsonPath(
                    "$.scopes_supported",
                    contains("family", "medical", "medical_write", "offline_access")))
            .andExpect(jsonPath("$.response_types_supported", contains("code")))
            .andExpect(
                jsonPath(
                    "$.grant_types_supported",
                    containsInAnyOrder("authorization_code", "refresh_token")))
            // Every Assistant is a public client with PKCE; registration refuses any other method.
            .andExpect(jsonPath("$.token_endpoint_auth_methods_supported", contains("none")))
            .andExpect(jsonPath("$.revocation_endpoint_auth_methods_supported", contains("none")))
            .andReturn()
            .getResponse()
            .getContentAsString();

    Map<String, Object> metadata = JsonPath.read(body, "$");
    assertThat(metadata.keySet())
        .containsExactlyInAnyOrder(
            "issuer",
            "authorization_endpoint",
            "token_endpoint",
            "token_endpoint_auth_methods_supported",
            "registration_endpoint",
            "revocation_endpoint",
            "revocation_endpoint_auth_methods_supported",
            "scopes_supported",
            "response_types_supported",
            "grant_types_supported",
            "code_challenge_methods_supported",
            "authorization_response_iss_parameter_supported");
  }

  @Test
  void endpointsTheAppDoesNotServeToAssistantsAreNotFound() throws Exception {
    for (String path :
        new String[] {
          "/oauth2/device_authorization",
          "/oauth2/device_verification",
          "/oauth2/introspect",
          "/oauth2/jwks"
        }) {
      new Browser(mvc).get(path).andExpect(status().isNotFound());
    }
    // The ones Spring answers on POST, with what a client would send.
    for (String path :
        new String[] {
          "/oauth2/device_authorization", "/oauth2/device_verification", "/oauth2/introspect"
        }) {
      new Browser(mvc)
          .postForm(path, Map.of("token", List.of("x"), "client_id", List.of("x")))
          .andExpect(status().isNotFound());
    }
  }

  @Test
  void theProtectedResourceIsMcpAndNamesTheAuthorizationServer() throws Exception {
    for (String path :
        new String[] {
          "/.well-known/oauth-protected-resource", "/.well-known/oauth-protected-resource/mcp"
        }) {
      new Browser(mvc)
          .get(path)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.resource").value("https://localhost/mcp"))
          .andExpect(jsonPath("$.authorization_servers", contains("https://localhost")))
          .andExpect(jsonPath("$.bearer_methods_supported", contains("header")))
          .andExpect(
              jsonPath("$.scopes_supported", contains("family", "medical", "medical_write")));
    }
  }
}
