package io.github.aborgatin.familyapp.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** An Assistant's token doesn't work on the iOS Shortcut's endpoints (spec #235, ticket #266). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class AssistantTokenOnShortcutTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  @Test
  void anAssistantsTokenIsNoShortcutKey() throws Exception {
    FreshInstallation.reset(jdbc);
    Browser anna = SyncRequests.bootstrapAnna(mvc);
    String bearer = "Bearer " + McpClients.claudeTokenOf(mvc, anna);

    // The token works where it belongs.
    int onMcp =
        mvc.perform(
                MockMvcRequestBuilders.post("/mcp")
                    .header("Authorization", bearer)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"))
            .andReturn()
            .getResponse()
            .getStatus();
    assertThat(onMcp).isNotIn(401, 403);

    mvc.perform(MockMvcRequestBuilders.get("/api/shortcut/folders").header("Authorization", bearer))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("shortcut_key.invalid"));
    mvc.perform(
            MockMvcRequestBuilders.post("/api/shortcut/links")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shared\":\"https://example.com\",\"folder\":\"Моё\"}"))
        .andExpect(status().isUnauthorized());
    assertThat(SyncRequests.changes(anna, "link")).isEmpty();
  }
}
