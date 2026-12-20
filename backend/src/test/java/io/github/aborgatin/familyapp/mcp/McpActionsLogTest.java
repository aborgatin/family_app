package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.ListOperations.add;
import static io.github.aborgatin.familyapp.ListOperations.list;
import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.mcp.actions.AssistantActions;
import io.modelcontextprotocol.client.McpSyncClient;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
 * The Assistant actions log (spec #167 "Assistant actions log"; ticket #174): a row per write tool
 * call that wrote something, read by Settings through {@code GET /api/assistants/actions}, own rows
 * only, pruned after 180 days.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class McpActionsLogTest {

  private static final String ACTIONS = "/api/assistants/actions";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired AssistantActions actions;
  @LocalServerPort int port;

  final Instant start = Instant.parse("2026-12-20T17:20:00Z");
  Browser anna;
  Browser boris;
  final UUID shop = UUID.randomUUID();
  final List<McpSyncClient> clients = new ArrayList<>();

  @BeforeEach
  void annaAndBoris() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.set(start);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    SyncRequests.pushApplied(
        anna, list(shop, "Mercadona", "SHOPPING", "SHARED"), add(UUID.randomUUID(), shop, "Хлеб"));
  }

  @AfterEach
  void closeClients() {
    clients.forEach(McpSyncClient::closeGracefully);
  }

  @Test
  void aWriteIsOneRowWithItsSummaryAndTheUrlOfWhatItChanged() throws Exception {
    call(assistantOf(anna), "add_items", items("Молоко", "Сыр", "хлеб"));

    String page = body(anna.get(ACTIONS).andExpect(status().isOk()));

    assertThat(JsonPath.<List<Object>>read(page, "$.actions")).hasSize(1);
    assertThat(JsonPath.<Map<String, Object>>read(page, "$.actions[0]"))
        .containsEntry("assistant", "CLAUDE")
        .containsEntry("at", "2026-12-20T17:20:00Z")
        .containsEntry("tool", "add_items")
        .containsEntry("summary", "Добавил 2 товара в «Mercadona», 1 пропустил")
        .containsEntry("url", "https://localhost/lists/" + shop);
    assertThat(JsonPath.<Boolean>read(page, "$.more")).isFalse();
  }

  @Test
  void aCallThatFailsOrWritesNothingIsNotLogged() throws Exception {
    McpSyncClient claude = assistantOf(anna);
    error(
        claude,
        "add_items",
        Map.of(
            "listId",
            shop.toString(),
            "items",
            List.of(Map.of("name", "Молоко", "dueDate", "2026-12-22"))));
    call(claude, "add_items", items("Хлеб"));
    call(claude, "create_list", Map.of("kind", "shopping", "name", "mercadona"));

    anna.get(ACTIONS).andExpect(status().isOk()).andExpect(jsonPath("$.actions").isEmpty());
    anna.get("/api/assistants").andExpect(jsonPath("$.hasActions").value(false));
  }

  @Test
  void eachMemberReadsOnlyTheirOwnRows() throws Exception {
    call(assistantOf(anna), "add_items", items("Молоко"));
    call(assistantOf(boris), "create_list", Map.of("kind", "todo", "name", "Гараж"));

    String annas = body(anna.get(ACTIONS));
    String boriss = body(boris.get(ACTIONS));

    assertThat(JsonPath.<List<String>>read(annas, "$.actions[*].summary"))
        .containsExactly("Добавил «Молоко» в «Mercadona»");
    assertThat(JsonPath.<List<String>>read(boriss, "$.actions[*].summary"))
        .containsExactly("Создал список «Гараж»");
    anna.get("/api/assistants").andExpect(jsonPath("$.hasActions").value(true));
  }

  @Test
  void theLogComesNewestFirstFiftyRowsAPage() throws Exception {
    McpSyncClient claude = assistantOf(anna);
    for (int i = 0; i < 51; i++) {
      clock.set(start.plus(Duration.ofMinutes(i)));
      call(claude, "add_items", items("Товар " + i));
    }

    String first = body(anna.get(ACTIONS));
    String second = body(anna.get(ACTIONS + "?page=1"));

    assertThat(JsonPath.<List<Object>>read(first, "$.actions")).hasSize(50);
    assertThat(JsonPath.<String>read(first, "$.actions[0].summary"))
        .isEqualTo("Добавил «Товар 50» в «Mercadona»");
    assertThat(JsonPath.<Boolean>read(first, "$.more")).isTrue();
    assertThat(JsonPath.<List<String>>read(second, "$.actions[*].summary"))
        .containsExactly("Добавил «Товар 0» в «Mercadona»");
    assertThat(JsonPath.<Boolean>read(second, "$.more")).isFalse();
  }

  @Test
  void thePruneDeletesRowsOlderThan180Days() throws Exception {
    McpSyncClient claude = assistantOf(anna);
    call(claude, "add_items", items("Старое"));
    clock.set(start.plus(Duration.ofDays(1)));
    call(claude, "add_items", items("Новое"));

    clock.set(start.plus(Duration.ofDays(180)).plusSeconds(1));
    actions.prune();

    assertThat(JsonPath.<List<String>>read(body(anna.get(ACTIONS)), "$.actions[*].summary"))
        .containsExactly("Добавил «Новое» в «Mercadona»");
  }

  private Map<String, Object> items(String... names) {
    return Map.of(
        "listId",
        shop.toString(),
        "items",
        List.of(names).stream().map(name -> Map.<String, Object>of("name", name)).toList());
  }

  private McpSyncClient assistantOf(Browser member) throws Exception {
    McpSyncClient client = McpClients.claudeOf(mvc, member, port);
    clients.add(client);
    return client;
  }

  private static String body(org.springframework.test.web.servlet.ResultActions result)
      throws Exception {
    return result.andReturn().getResponse().getContentAsString();
  }
}
