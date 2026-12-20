package io.github.aborgatin.familyapp.sync.internal;

import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.sync.Writes;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/** {@link Writes} by the push of {@link SyncService}. */
@Component
class SyncWrites implements Writes {

  private final SyncService sync;

  SyncWrites(SyncService sync) {
    this.sync = sync;
  }

  @Override
  public List<Outcome> push(UUID memberId, @Nullable String via, List<Write> writes) {
    return sync.pushAll(memberId, via, false, writes);
  }

  @Override
  public List<Outcome> pushQuietly(UUID memberId, @Nullable String via, List<Write> writes) {
    return sync.pushAll(memberId, via, true, writes);
  }
}
