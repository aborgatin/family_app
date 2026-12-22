package io.github.aborgatin.familyapp.home;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The {@link ModuleChoices} query API for other modules, on the repository. */
@Service
@Transactional(readOnly = true)
class ModuleChoiceQueries implements ModuleChoices {

  private final ModuleChoiceRepository choices;

  ModuleChoiceQueries(ModuleChoiceRepository choices) {
    this.choices = choices;
  }

  @Override
  public boolean turnedOn(UUID memberId, String module) {
    return choices.existsByMemberIdAndModuleAndShownTrue(memberId, module);
  }
}
