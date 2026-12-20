package io.github.aborgatin.familyapp.ideas;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Ideas. No delete methods: they are syncable and deletes are soft (S2). */
interface IdeaRepository extends Repository<Idea, UUID> {

  Idea saveAndFlush(Idea idea);

  /** Including soft-deleted ones. */
  Optional<Idea> findById(UUID id);

  /** Every Idea not deleted. */
  List<Idea> findByDeletedFalse();

  /** Every Idea written after this Version, deleted ones included (for the pull). */
  List<Idea> findByVersionGreaterThan(long version);
}
