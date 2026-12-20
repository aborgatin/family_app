package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.error.ApiException;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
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

  /**
   * {@code goals.disabled} (409) unless the Member's Goals switch is on: an Assistant's Goals
   * write.
   */
  @Transactional(readOnly = true)
  public void requireOn(UUID memberId) {
    if (!isOn(memberId)) {
      throw new ApiException(HttpStatus.CONFLICT, GoalsOverview.DISABLED, Map.of());
    }
  }
}
