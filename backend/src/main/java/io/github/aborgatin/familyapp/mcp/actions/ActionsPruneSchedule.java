package io.github.aborgatin.familyapp.mcp.actions;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Prunes the Assistant actions log once a day, at 04:10 in the installation's time zone, in the
 * running app only: not in an operator command, and not in tests, which set {@code
 * mcp.actions.prune.enabled} to {@code false} and call {@link AssistantActions#prune} themselves.
 * The {@code mcp} module's own job (spec #167): the notifications scheduler step is a fixed list of
 * push work, not an extension point.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnWebApplication
@ConditionalOnProperty(name = "mcp.actions.prune.enabled", matchIfMissing = true)
class ActionsPruneSchedule {

  private static final Logger log = LoggerFactory.getLogger(ActionsPruneSchedule.class);

  private final AssistantActions actions;

  ActionsPruneSchedule(AssistantActions actions) {
    this.actions = actions;
  }

  @Scheduled(cron = "0 10 4 * * *")
  void prune() {
    int pruned = actions.prune();
    if (pruned > 0) {
      log.info("Pruned {} Assistant actions older than {}", pruned, AssistantActions.KEPT);
    }
  }
}
