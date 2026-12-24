package io.github.aborgatin.familyapp.links.shortcut;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.family.PasswordResetCompleted;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * A Member's Shortcut keys (GLOSSARY; spec #235, ticket #266), one per phone: 32 random bytes in
 * base64url, answered once by {@link #create}. Only the SHA-256 is kept, so nothing can show a key
 * again. The rows are looked up on every call, so a revoked key stops at once.
 */
@Component
class ShortcutKeys {

  private static final int KEY_BYTES = 32;
  private static final int MAX_NAME = 100;

  private final JdbcTemplate jdbc;
  private final Members members;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  ShortcutKeys(JdbcTemplate jdbc, Members members, Clock clock) {
    this.jdbc = jdbc;
    this.members = members;
    this.clock = clock;
  }

  /** A key as its Member sees it later: never the key itself. */
  record Listed(UUID id, String name, Instant createdAt, @Nullable Instant lastUsedAt) {}

  /** A new key with its text, the only time it is there. Not to be logged. */
  record Created(UUID id, String name, Instant createdAt, String key) {

    /** Without the key, so that no log line can hold it. */
    @Override
    public String toString() {
      return "Created[id=" + id + "]";
    }
  }

  /** The Member's keys, the newest first. */
  @Transactional(readOnly = true)
  List<Listed> of(UUID memberId) {
    return jdbc.query(
        """
        SELECT id, name, created_at, last_used_at FROM shortcut_key
        WHERE member_id = ? ORDER BY created_at DESC, id
        """,
        (row, i) -> {
          Timestamp lastUsed = row.getTimestamp("last_used_at");
          return new Listed(
              row.getObject("id", UUID.class),
              row.getString("name"),
              row.getTimestamp("created_at").toInstant(),
              lastUsed == null ? null : lastUsed.toInstant());
        },
        memberId);
  }

  /** A new key for the phone the Member calls {@code name}. */
  @Transactional
  Created create(UUID memberId, @Nullable String name) {
    FieldErrors errors = new FieldErrors();
    String deviceName = errors.requiredText("name", name, MAX_NAME);
    errors.throwIfAny();
    byte[] secret = new byte[KEY_BYTES];
    random.nextBytes(secret);
    String key = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
    // As the database keeps it, so the list answers the same moment.
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO shortcut_key (id, member_id, name, key_hash, created_at)
        VALUES (?, ?, ?, ?, ?)
        """,
        id,
        memberId,
        deviceName,
        hash(key),
        Timestamp.from(now));
    return new Created(id, deviceName, now, key);
  }

  /** Ends the key if it is this Member's; otherwise nothing happens. */
  @Transactional
  void revoke(UUID id, UUID memberId) {
    jdbc.update("DELETE FROM shortcut_key WHERE id = ? AND member_id = ?", id, memberId);
  }

  /** Whose a key is. */
  record Holder(UUID keyId, UUID memberId) {}

  /** The key's Member, or empty when it is wrong or revoked, or its Member is gone. */
  @Transactional(readOnly = true)
  Optional<Holder> holder(String key) {
    return jdbc
        .query(
            "SELECT id, member_id FROM shortcut_key WHERE key_hash = ?",
            (row, i) ->
                new Holder(row.getObject("id", UUID.class), row.getObject("member_id", UUID.class)),
            (Object) hash(key))
        .stream()
        .findFirst()
        .filter(holder -> members.byId(holder.memberId()).isPresent());
  }

  /** The key was used now. */
  @Transactional
  void used(UUID keyId) {
    jdbc.update(
        "UPDATE shortcut_key SET last_used_at = ? WHERE id = ?",
        Timestamp.from(clock.instant()),
        keyId);
  }

  /**
   * A Password reset ends the Member's keys, as it ends their sessions and Assistant connections:
   * in the reset's own transaction, where the event is published.
   */
  @EventListener
  void passwordReset(PasswordResetCompleted reset) {
    jdbc.update("DELETE FROM shortcut_key WHERE member_id = ?", reset.memberId());
  }

  private static byte[] hash(String key) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform has SHA-256", e);
    }
  }
}
