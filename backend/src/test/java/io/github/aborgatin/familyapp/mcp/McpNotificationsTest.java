package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.ListOperations.list;
import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FakePushGateway;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.PushDevices;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.notifications.SchedulerStep;
import io.modelcontextprotocol.client.McpSyncClient;
import java.time.Duration;
import java.time.Instant;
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
 * Notifications through an Assistant (spec #167; ticket #175), end to end: Items an Assistant adds
 * over {@code /mcp} reach the other Member as a Notification that names the Assistant. The Batch
 * rules for {@code via} (mixed origins, two Assistants) are in {@code notifications.BatchesTest}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, FakePushGateway.Config.class})
class McpNotificationsTest {

  static final String ANNA_PHONE = "https://web.push.apple.com/anna-phone";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired FakePushGateway gateway;
  @Autowired SchedulerStep step;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  McpSyncClient claude;

  @BeforeEach
  void annaAndBoris() throws Exception {
    FreshInstallation.reset(jdbc);
    gateway.reset();
    clock.set(Instant.now());
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    PushDevices.switchNotifications(anna, true);
    PushDevices.subscribe(anna, ANNA_PHONE).andExpect(status().isNoContent());
  }

  @AfterEach
  void closeClient() {
    if (claude != null) {
      claude.closeGracefully();
    }
  }

  @Test
  void itemsAnAssistantAddsAreANotificationThroughIt() throws Exception {
    UUID shop = UUID.randomUUID();
    SyncRequests.pushApplied(anna, list(shop, "Супермаркет", "SHOPPING", "SHARED"));
    step.run(); // nothing is pending yet
    claude = McpClients.claudeOf(mvc, boris, port);

    call(
        claude,
        "add_items",
        Map.of(
            "listId",
            shop.toString(),
            "items",
            List.of(Map.of("name", "Молоко"), Map.of("name", "Хлеб"))));
    clock.set(clock.instant().plus(Duration.ofMinutes(2)));
    step.run();

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(gateway.pushes().get(0).payloadJson().get("via").asText()).isEqualTo("Claude");
    assertThat(gateway.pushes().get(0).payloadJson().get("addedCount").asInt()).isEqualTo(2);
  }
}
