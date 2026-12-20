package io.github.aborgatin.familyapp.mcp.actions;

import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.mcp.actions.AssistantActions.Action;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * «Действия ассистентов» in Settings (spec #167 "Assistant actions log"), online only: the
 * signed-in Member's own log, newest first, a page of 50 rows at a time.
 */
@ConditionalOnWebApplication
@RestController
class ActionsController {

  private final AssistantActions actions;
  private final Members members;

  ActionsController(AssistantActions actions, Members members) {
    this.actions = actions;
    this.members = members;
  }

  /** A page of the log, and whether another page follows. */
  record Page(List<Action> actions, boolean more) {}

  @GetMapping("/api/assistants/actions")
  Page actions(@RequestParam(defaultValue = "0") int page) {
    List<Action> rows = actions.page(members.current().id(), Math.max(page, 0));
    boolean more = rows.size() > AssistantActions.PAGE;
    return new Page(more ? rows.subList(0, AssistantActions.PAGE) : rows, more);
  }
}
