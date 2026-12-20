package io.github.aborgatin.familyapp.ideas;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/**
 * Comments of Ideas' Discussions. No delete methods: they are syncable and deletes are soft (S2).
 */
interface IdeaCommentRepository extends Repository<IdeaComment, UUID> {

  IdeaComment saveAndFlush(IdeaComment comment);

  /** Including soft-deleted ones. */
  Optional<IdeaComment> findById(UUID id);

  /** The Idea's comments not deleted yet. */
  List<IdeaComment> findByIdeaIdAndDeletedFalse(UUID ideaId);

  /** Every comment not deleted, of every Idea. */
  List<IdeaComment> findByDeletedFalse();

  /** Every comment written after this Version, deleted ones included (for the pull). */
  List<IdeaComment> findByVersionGreaterThan(long version);
}
