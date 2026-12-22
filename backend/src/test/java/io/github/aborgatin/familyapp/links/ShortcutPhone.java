package io.github.aborgatin.familyapp.links;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * The iOS Shortcut «В Семью» on one phone (#266): no cookies, only its Shortcut key, sent as {@code
 * Authorization: Bearer}, from an address of its own.
 */
record ShortcutPhone(MockMvc mvc, String key, String ip) {

  static final String FOLDERS = "/api/shortcut/folders";
  static final String LINKS = "/api/shortcut/links";

  private static final ObjectMapper JSON = new ObjectMapper();

  /** A key as its creation answers it: the one time {@code key} is shown. */
  record NewKey(String id, String key) {}

  static NewKey newKey(Browser member, String name) throws Exception {
    String body =
        member
            .postJson("/api/shortcut-keys", JSON.writeValueAsString(Map.of("name", name)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return new NewKey(JsonPath.read(body, "$.id"), JsonPath.read(body, "$.key"));
  }

  /** A phone whose key the Member logged in on {@code member} has just created. */
  static ShortcutPhone of(MockMvc mvc, Browser member) throws Exception {
    return with(mvc, newKey(member, "iPhone").key());
  }

  static ShortcutPhone with(MockMvc mvc, String key) {
    return new ShortcutPhone(mvc, key, Browser.newDeviceIp());
  }

  ResultActions folders() throws Exception {
    return send(MockMvcRequestBuilders.get(FOLDERS));
  }

  /** Saves what the share sheet gave ({@code shared}) into the Folder chosen from the list. */
  ResultActions save(String shared, String folder) throws Exception {
    return save(Map.of("shared", shared, "folder", folder));
  }

  ResultActions save(Map<String, Object> body) throws Exception {
    return send(
        MockMvcRequestBuilders.post(LINKS)
            .contentType(MediaType.APPLICATION_JSON)
            .content(JSON.writeValueAsString(body)));
  }

  ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(
        request
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + key)
            .with(
                r -> {
                  r.setRemoteAddr(ip);
                  return r;
                }));
  }
}
