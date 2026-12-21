package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A Goals tool answers {@code goals.disabled} while the Member's Goals switch is off before it
 * checks its arguments (backend-mcp.md, the Goals writes), so an Assistant learns first that the
 * Member must turn «Цели и сферы» on. A Goals tool is one whose description says {@code
 * goals.disabled while «Цели и сферы» is off}: a new one is checked here as soon as its description
 * says so.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class McpGoalsSwitchFirstTest {

  private static final String GOALS_TOOL = "goals.disabled while «Цели и сферы» is off";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @LocalServerPort int port;

  Browser anna;
  McpClients clients;

  @BeforeEach
  void anna() throws Exception {
    clients = new McpClients(mvc, port);
    FreshInstallation.reset(jdbc);
    clock.setToday(LocalDate.of(2026, 12, 20));
    anna = SyncRequests.bootstrapAnna(mvc);
  }

  @AfterEach
  void closeClients() {
    clients.close();
  }

  @Test
  void everyGoalsToolAnswersGoalsDisabledBeforeItsArguments() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);
    McpClients.switchGoals(anna, false);
    List<McpSchema.Tool> goalsTools =
        claude.listTools().tools().stream()
            .filter(tool -> tool.description().replaceAll("\\s+", " ").contains(GOALS_TOOL))
            .toList();
    assertThat(goalsTools)
        .extracting(McpSchema.Tool::name)
        .as("the Goals tools found by their description")
        .contains(
            "get_goals_overview",
            "get_month_review",
            "check_in",
            "rate_month",
            "set_goal_value",
            "save_review_answers",
            "create_goal",
            "update_goal",
            "create_habit",
            "update_habit");

    for (McpSchema.Tool tool : goalsTools) {
      // Every argument left out, then every argument of the wrong type.
      Map<String, Object> wrong = new HashMap<>();
      tool.inputSchema().properties().keySet().forEach(name -> wrong.put(name, List.of()));
      for (Map<String, Object> arguments : List.of(Map.<String, Object>of(), wrong)) {
        String code = JsonPath.read(error(claude, tool.name(), arguments), "$.code");
        assertThat(code).as("%s(%s)", tool.name(), arguments).isEqualTo("goals.disabled");
      }
    }
  }
}
