package io.github.aborgatin.familyapp;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * {@code Strict-Transport-Security} comes from Caddy alone (#182; deployment.md, Caddy): the app
 * adds none, so a response carries the header once. Requests arrive as from Caddy over HTTPS, the
 * case in which Spring Security would add it, to each of the five security chains.
 */
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "TRUSTED_PROXIES=127\\.0\\.0\\.1")
// The same context as ForwardedHeadersTest.FromTheTrustedProxy, so the run starts no new one.
@Import({PostgresTestcontainer.class, ForwardedHeadersTest.RequestEcho.class})
class StrictTransportSecurityTest {

  @Autowired TestRestTemplate http;

  @Test
  void noChainOfTheAppAddsStrictTransportSecurity() {
    for (String path :
        new String[] {
          "/", // the web bundle's chain
          "/.well-known/oauth-authorization-server", // the OAuth server's
          "/mcp", // the MCP endpoint's
          "/api/shortcut/folders", // the iOS Shortcut's
          "/api/downloader/jobs", // the downloader's
          "/api/auth/session" // the API's
        }) {
      HttpHeaders headers = new HttpHeaders();
      headers.add("X-Forwarded-For", "203.0.113.7");
      headers.add("X-Forwarded-Proto", "https");
      ResponseEntity<String> response =
          http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
      assertThat(response.getHeaders().get("Strict-Transport-Security")).as(path).isNull();
    }
  }
}
