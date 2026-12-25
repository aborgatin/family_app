package io.github.aborgatin.familyapp.lessons;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Courses. No delete methods: they are syncable and deletes are soft (S2). */
interface CourseRepository extends Repository<Course, UUID> {

  Course saveAndFlush(Course course);

  /** Including soft-deleted ones, so an upsert can tell "deleted" from "new". */
  Optional<Course> findById(UUID id);

  /** These Courses, deleted ones included (whose a row of theirs is, for the pull). */
  List<Course> findByIdIn(Collection<UUID> ids);

  /** Every Course that isn't deleted, whoever's it is: the caller filters by who may see it. */
  List<Course> findByDeletedFalse();

  /** The Child's Courses that aren't deleted. */
  List<Course> findByChildIdAndDeletedFalse(UUID childId);

  /** Every Course written after this Version, deleted ones included (for the pull). */
  List<Course> findByVersionGreaterThan(long version);
}
