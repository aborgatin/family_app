package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.sync.SyncLock;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Makes a change in a transaction of its own under the {@link SyncLock}: for what gets pages and
 * files with neither open, and then writes what came of it.
 */
@Component
class LockedChanges {

  private final SyncLock lock;
  private final TransactionTemplate transaction;

  LockedChanges(SyncLock lock, TransactionTemplate transaction) {
    this.lock = lock;
    this.transaction = transaction;
  }

  void make(Runnable change) {
    makeIf(
        () -> {
          change.run();
          return true;
        });
  }

  /** Answers what the change does; {@code false} undoes nothing. */
  boolean makeIf(BooleanSupplier change) {
    return Boolean.TRUE.equals(
        transaction.execute(
            status -> {
              lock.lock();
              return change.getAsBoolean();
            }));
  }
}
