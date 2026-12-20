package io.github.aborgatin.familyapp.mcp;

import io.github.aborgatin.familyapp.mcp.actions.AssistantActions;
import io.github.aborgatin.familyapp.mcp.server.AssistantUploads;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * The {@code mcp} module's own daily job (spec #167), at 04:10 in the installation's time zone, in
 * the running app only (not in an operator command): prunes the Assistant actions log and the
 * expired upload URLs of {@code start_upload} (#180). The notifications scheduler step is a fixed
 * list of push work, not an extension point. Tests call {@link #prune} themselves with {@code
 * TestClock}; the cron never fires during a test.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnWebApplication
@ConditionalOnProperty(name = "mcp.prune.enabled", matchIfMissing = true)
class McpPruneSchedule {

  private static final Logger log = LoggerFactory.getLogger(McpPruneSchedule.class);

  private final AssistantActions actions;
  private final AssistantUploads uploads;

  McpPruneSchedule(AssistantActions actions, AssistantUploads uploads) {
    this.actions = actions;
    this.uploads = uploads;
  }

  @Scheduled(cron = "0 10 4 * * *")
  void prune() {
    int pruned = actions.prune();
    if (pruned > 0) {
      log.info("Pruned {} Assistant actions older than {}", pruned, AssistantActions.KEPT);
    }
    int expired = uploads.prune();
    if (expired > 0) {
      log.info("Pruned {} expired Assistant upload URLs", expired);
    }
  }
}
