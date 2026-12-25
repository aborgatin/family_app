package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.error.ApiException;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * The Courses a Member sees, deleted ones included: a Child's, and the Member's own ({@code
 * family.Person}). Another Member's, or one that never existed, is {@code lessons.not_found}.
 */
@Component
class VisibleCourses {

  private final CourseRepository courses;

  VisibleCourses(CourseRepository courses) {
    this.courses = courses;
  }

  Optional<Course> find(UUID id, UUID memberId) {
    return courses.findById(id).filter(course -> course.person().visibleTo(memberId));
  }

  /** Those of these Courses the Member sees. */
  Set<UUID> among(Collection<UUID> ids, UUID memberId) {
    return courses.findByIdIn(ids).stream()
        .filter(course -> course.person().visibleTo(memberId))
        .map(Course::id)
        .collect(Collectors.toSet());
  }

  /** The rejection of an operation on what the Member can't see, or that isn't there. */
  static ApiException notFound(String param, UUID id) {
    return new ApiException(
        HttpStatus.NOT_FOUND, "lessons.not_found", Map.of(param, id.toString()));
  }
}
