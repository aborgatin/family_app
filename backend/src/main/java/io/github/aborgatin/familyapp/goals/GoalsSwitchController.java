package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.family.Members;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Goals switch in Settings (spec #151 "The Goals switch"): online only by design (S4
 * exception), like the Notifications switch. The profile it writes reaches the Member's devices
 * through the pull.
 */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/goals")
class GoalsSwitchController {

  private final Members members;
  private final GoalsProfileService profiles;

  GoalsSwitchController(Members members, GoalsProfileService profiles) {
    this.members = members;
    this.profiles = profiles;
  }

  /**
   * Turns the current Member's switch on or off: {@code {enabled}} (required), answering {@code
   * {enabled}}. Idempotent.
   */
  @PutMapping("/switch")
  Map<String, Object> turn(@RequestBody Switch body) {
    FieldErrors errors = new FieldErrors();
    if (body.enabled() == null) {
      errors.add("enabled", FieldErrors.REQUIRED);
    }
    errors.throwIfAny();
    boolean enabled = profiles.turn(members.current().id(), Boolean.TRUE.equals(body.enabled()));
    return Map.of("enabled", enabled);
  }

  record Switch(@Nullable Boolean enabled) {}
}
