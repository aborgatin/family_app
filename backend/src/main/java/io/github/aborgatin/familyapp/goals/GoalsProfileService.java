package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.family.FamilyLock;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Goals switch (spec #151 "The Goals switch", ticket #154) and the {@code goals_profile} table
 * of the sync pull. The switch changes only through {@link #turn} (REST, online only); the push
 * rejects every operation on the table.
 */
@Service
class GoalsProfileService implements SyncableTable {

  private final GoalsProfileRepository profiles;
  private final LifeAreaService lifeAreas;
  private final FamilyLock familyLock;

  GoalsProfileService(
      GoalsProfileRepository profiles, LifeAreaService lifeAreas, FamilyLock familyLock) {
    this.profiles = profiles;
    this.lifeAreas = lifeAreas;
    this.familyLock = familyLock;
  }

  @Override
  public String name() {
    return "goals_profile";
  }

  /**
   * Turns the Member's switch on or off, idempotently: the first time on creates their profile
   * (under the Family lock, so two devices never make two); off keeps it, switched off, and with no
   * profile yet does nothing. Turning it on while the profile's {@code areasSeeded} is not set
   * creates the starter Life areas and sets it, in the same transaction (#155), so they are created
   * once. Turning it off deletes nothing. Returns whether it is on.
   */
  @Transactional
  boolean turn(UUID memberId, boolean enabled) {
    familyLock.lock();
    Optional<GoalsProfile> existing = profiles.findByMemberIdAndDeletedFalse(memberId);
    if (existing.isEmpty() && !enabled) {
      return false;
    }
    // Created by the server, never by a client: its id is the server's (not a client row, S3).
    GoalsProfile profile =
        existing.orElseGet(() -> new GoalsProfile(UUID.randomUUID(), memberId, true));
    boolean changed = existing.isEmpty() || profile.enabled() != enabled;
    profile.switchTo(enabled);
    if (enabled && !profile.areasSeeded()) {
      lifeAreas.seed(profile.owner());
      profile.markAreasSeeded();
      changed = true;
    }
    if (changed) {
      profiles.saveAndFlush(profile);
    }
    return enabled;
  }

  /**
   * Pull-only: every operation is {@code sync.read_only}, except one on another Member's profile,
   * which is {@code goals.not_found} (the visibility rule, {@link Owner}).
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<GoalsProfile> existing = profiles.findById(operation.id());
    if (existing.isPresent() && !existing.get().owner().visibleTo(operation.memberId())) {
      throw Owner.notFound("goalsProfileId", operation.id());
    }
    return SyncableTable.super.apply(operation);
  }

  /** Only the Member's own profile: another Member's is left out, not even tombstoned. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        profiles.findByVersionGreaterThan(version).stream()
            .filter(profile -> profile.owner().visibleTo(memberId))
            .toList(),
        (profile, fields) -> {
          fields.put("memberId", profile.owner().memberId());
          fields.put("enabled", profile.enabled());
          fields.put("areasSeeded", profile.areasSeeded());
        });
  }
}
