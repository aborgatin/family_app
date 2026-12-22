package io.github.aborgatin.familyapp.home;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Module choices. No delete methods: they are syncable, and never deleted. */
interface ModuleChoiceRepository extends Repository<ModuleChoice, UUID> {

  ModuleChoice saveAndFlush(ModuleChoice choice);

  Optional<ModuleChoice> findById(UUID id);

  boolean existsByMemberIdAndModule(UUID memberId, String module);

  boolean existsByMemberIdAndModuleAndShownTrue(UUID memberId, String module);

  /** Every Module choice written after this Version (for the pull). */
  List<ModuleChoice> findByVersionGreaterThan(long version);
}
