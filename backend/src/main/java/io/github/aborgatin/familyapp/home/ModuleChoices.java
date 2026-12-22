package io.github.aborgatin.familyapp.home;

import java.util.UUID;

/** What other modules may ask about Members' Module choices: read-only. */
public interface ModuleChoices {

  /**
   * Whether the Member themselves turned the Module on: only a stored {@code shown} of true counts,
   * so not a Member who never chose. That is the rule for a Trial Module, which is off by default;
   * a live Module is on for them, so its Notifications must not ask this. {@code module} is the
   * Module's id in the web app ({@code links}).
   */
  boolean turnedOn(UUID memberId, String module);
}
