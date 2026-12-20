package io.github.aborgatin.familyapp.goals;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Whether a Member's Goals switch («Цели и сферы») is on, for other modules (an Assistant's {@code
 * whoami}, spec #167). Off for a Member who never turned it on.
 */
@Component
public class GoalsSwitch {

  private final GoalsProfileRepository profiles;

  GoalsSwitch(GoalsProfileRepository profiles) {
    this.profiles = profiles;
  }

  @Transactional(readOnly = true)
  public boolean isOn(UUID memberId) {
    return profiles
        .findByMemberIdAndDeletedFalse(memberId)
        .map(GoalsProfile::enabled)
        .orElse(false);
  }
}
