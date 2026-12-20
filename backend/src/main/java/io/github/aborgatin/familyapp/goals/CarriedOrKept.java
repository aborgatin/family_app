package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.sync.Operation;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.lang.Nullable;

/**
 * Picks each field an upsert writes (sync.md, "an upsert of a known id changes only the fields it
 * carries"): read from the operation when it carries the field, or when there is nothing {@code
 * kept} yet (a new row); otherwise the kept value.
 */
record CarriedOrKept<D>(Operation operation, @Nullable D kept) {

  @Nullable
  <T> T field(String name, Supplier<T> read, Function<D, T> keep) {
    return kept == null || operation.has(name) ? read.get() : keep.apply(kept);
  }
}
