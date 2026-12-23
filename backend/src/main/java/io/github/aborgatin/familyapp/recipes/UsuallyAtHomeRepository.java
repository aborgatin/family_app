package io.github.aborgatin.familyapp.recipes;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** What is usually at home. No delete methods: the table is syncable (S2). */
interface UsuallyAtHomeRepository extends Repository<UsuallyAtHome, UUID> {

  UsuallyAtHome saveAndFlush(UsuallyAtHome row);

  Optional<UsuallyAtHome> findById(UUID id);

  /** The names set as at home. */
  List<UsuallyAtHome> findByAtHomeTrueAndDeletedFalse();

  /** Every row written after this Version (for the pull). */
  List<UsuallyAtHome> findByVersionGreaterThan(long version);
}
