package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.sync.SyncedRecord;
import java.util.UUID;

/**
 * A syncable row that belongs to a Course: seen with it and deleted with it ({@link CourseTable}).
 */
interface CourseRow extends SyncedRecord {

  UUID courseId();

  /** Soft delete (S2): the row stays and its Version advances. */
  void markDeleted();
}
