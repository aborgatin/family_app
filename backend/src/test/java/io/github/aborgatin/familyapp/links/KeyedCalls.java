package io.github.aborgatin.familyapp.links;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.aborgatin.familyapp.Browser;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Calls with a key of its own instead of a session, as {@link ShortcutPhone} and {@link
 * TestDownloader} make them, and the check that such a key opens nothing but its own path.
 */
final class KeyedCalls {

  private KeyedCalls() {}

  /** Sends the request from this address, with the key as {@code Authorization: Bearer}. */
  static ResultActions send(
      MockMvc mvc, String key, String ip, MockHttpServletRequestBuilder request) throws Exception {
    return from(mvc, ip, request.header(HttpHeaders.AUTHORIZATION, "Bearer " + key));
  }

  private static ResultActions from(MockMvc mvc, String ip, MockHttpServletRequestBuilder request)
      throws Exception {
    return mvc.perform(
        request.with(
            r -> {
              r.setRemoteAddr(ip);
              return r;
            }));
  }

  /**
   * Asks every endpoint the app has but those under {@code ownPath}, with the key, with a wrong one
   * and without any: the answers must be the same. All carry a CSRF token, so that no write is
   * refused for the lack of one. Returns what it asked, as {@code GET /api/…}.
   */
  static List<String> assertOpensNothingBut(
      String ownPath, String key, String ip, MockMvc mvc, RequestMappingHandlerMapping endpoints)
      throws Exception {
    String token = csrfToken(mvc);
    List<String> compared = new ArrayList<>();
    for (Endpoint endpoint : everyEndpointBut(ownPath, endpoints)) {
      MockHttpServletResponse withKey =
          send(mvc, key, ip, endpoint.request(token)).andReturn().getResponse();
      for (ResultActions stranger :
          List.of(
              from(mvc, ip, endpoint.request(token)),
              send(mvc, "nobody", ip, endpoint.request(token)))) {
        MockHttpServletResponse answer = stranger.andReturn().getResponse();
        assertThat(withKey.getStatus()).as(endpoint.toString()).isEqualTo(answer.getStatus());
        assertThat(withKey.getContentAsString())
            .as(endpoint.toString())
            .isEqualTo(answer.getContentAsString());
      }
      compared.add(endpoint.toString());
    }
    return compared;
  }

  private static String csrfToken(MockMvc mvc) throws Exception {
    Browser stranger = new Browser(mvc);
    stranger.openApp();
    return stranger.cookie("XSRF-TOKEN");
  }

  private record Endpoint(HttpMethod method, String path) {

    MockHttpServletRequestBuilder request(String csrfToken) {
      return MockMvcRequestBuilders.request(method, path)
          .contentType(MediaType.APPLICATION_JSON)
          .content("{}")
          .cookie(new Cookie("XSRF-TOKEN", csrfToken))
          .header("X-XSRF-TOKEN", csrfToken);
    }

    @Override
    public String toString() {
      return method + " " + path;
    }
  }

  /** The app's endpoints, their path variables filled in; {@code /mcp} and the actuator's. */
  private static List<Endpoint> everyEndpointBut(
      String ownPath, RequestMappingHandlerMapping endpoints) {
    List<Endpoint> found = new ArrayList<>();
    endpoints
        .getHandlerMethods()
        .forEach(
            (mapping, handler) -> {
              Set<RequestMethod> methods = mapping.getMethodsCondition().getMethods();
              for (String pattern : mapping.getPatternValues()) {
                // Spring's error page is no endpoint: it answers the time.
                if (pattern.startsWith(ownPath) || pattern.equals("/error")) {
                  continue;
                }
                String path =
                    pattern.replaceAll("\\{[^}]+}", "00000000-0000-4000-8000-000000000000");
                for (RequestMethod method :
                    methods.isEmpty() ? Set.of(RequestMethod.GET, RequestMethod.POST) : methods) {
                  found.add(new Endpoint(method.asHttpMethod(), path));
                }
              }
            });
    found.add(new Endpoint(HttpMethod.GET, "/mcp"));
    found.add(new Endpoint(HttpMethod.POST, "/mcp"));
    found.add(new Endpoint(HttpMethod.GET, "/actuator/info"));
    return found;
  }
}
