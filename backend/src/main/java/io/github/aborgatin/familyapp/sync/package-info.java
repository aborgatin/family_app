/**
 * The {@code sync} module (spec #3 "Backend modules"; ADR-0003): the push and pull endpoints, the
 * push transaction and its lock call, and the interface each module implements per syncable table
 * ({@link io.github.aborgatin.familyapp.sync.SyncableTable}), with the helpers every table uses
 * ({@code Outcome.deleteWins}, {@code SyncRow.changes}). Modules that own syncable tables depend on
 * this one ({@code family → sync}, {@code lists → sync}); it depends on none of them. Types in this
 * package are the public API: {@code SyncableTable} with the {@link Operation} it receives and the
 * {@link Outcome} it answers, {@link SyncedRecord} and {@link SyncRow} for its rows, {@link
 * TimeOfDay}, the wire's {@code HH:MM}, {@link NameBasedId}, the ids of rows that exist once per
 * something, the {@link SyncLock} every write takes first, the {@link SyncableWriteStarted} event,
 * and {@link Writes} with {@link Write}, the push for writes the server makes for a Member; {@code
 * sync.internal} is internal.
 */
@ApplicationModule(displayName = "Sync")
package io.github.aborgatin.familyapp.sync;

import org.springframework.modulith.ApplicationModule;
