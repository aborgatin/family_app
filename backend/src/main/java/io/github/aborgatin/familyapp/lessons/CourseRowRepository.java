package io.github.aborgatin.familyapp.lessons;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.Repository;

/**
 * What {@link CourseTable} needs of the repository of a table whose rows belong to a Course. No
 * delete methods: they are syncable and deletes are soft (S2).
 */
@NoRepositoryBean
interface CourseRowRepository<R extends CourseRow> extends Repository<R, UUID> {

  R saveAndFlush(R row);

  /** Including soft-deleted ones. */
  Optional<R> findById(UUID id);

  /** The Course's rows that aren't deleted. */
  List<R> findByCourseIdAndDeletedFalse(UUID courseId);

  /** The rows of these Courses that aren't deleted. */
  List<R> findByCourseIdInAndDeletedFalse(Collection<UUID> courseIds);

  /** Every row written after this Version, deleted ones included (for the pull). */
  List<R> findByVersionGreaterThan(long version);
}
