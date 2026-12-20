package io.github.aborgatin.familyapp.mcp.oauth;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * A Member's connected Assistants (spec #167 "Settings «Ассистенты»"). A connection is an
 * authorization whose tokens still work (its access or refresh token unexpired); an Assistant is
 * connected when at least one of its clients has one, so claude.ai and every Claude Code install
 * are one «Claude». Each call to {@code /mcp} records the time on its authorization; an Assistant's
 * last call is the latest over all of them, and its Medical permissions are those any one of them
 * holds.
 */
@Component
class Connections {

  /**
   * One connected Assistant, its last call ({@code null} before its first), and its Medical
   * permissions: {@code read} when one of its authorizations has the {@code medical} scope, {@code
   * write} too when one has {@code medical_write} with it, the write the {@code /mcp} chain honours
   * ({@link Scopes#grantable}): {@code medical_write} alone on an authorization writes nothing.
   */
  record Connection(Assistant assistant, @Nullable Instant lastCall, List<String> medical) {}

  private final JdbcTemplate jdbc;
  private final Clock clock;

  Connections(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  List<Connection> of(UUID member) {
    Timestamp now = Timestamp.from(clock.instant());
    return jdbc.query(
        """
        SELECT c.assistant, max(k.called_at) AS last_call,
               bool_or(? = ANY(string_to_array(a.authorized_scopes, ','))) AS medical,
               bool_or(? = ANY(string_to_array(a.authorized_scopes, ','))
                       AND ? = ANY(string_to_array(a.authorized_scopes, ','))) AS medical_write
        FROM oauth2_authorization a
        JOIN assistant_client c ON c.registered_client_id = a.registered_client_id
        LEFT JOIN assistant_call k ON k.authorization_id = a.id
        WHERE a.principal_name = ?
          AND (a.access_token_expires_at > ? OR a.refresh_token_expires_at > ?)
        GROUP BY c.assistant
        ORDER BY c.assistant
        """,
        (row, i) -> {
          Timestamp lastCall = row.getTimestamp("last_call");
          return new Connection(
              Assistant.valueOf(row.getString("assistant")),
              lastCall == null ? null : lastCall.toInstant(),
              Scopes.medicalPermissions(
                  row.getBoolean("medical"), row.getBoolean("medical_write")));
        },
        Scopes.MEDICAL,
        Scopes.MEDICAL,
        Scopes.MEDICAL_WRITE,
        member.toString(),
        now,
        now);
  }

  /** The Assistant of a registered client, by its id in {@code oauth2_registered_client}. */
  @Transactional(readOnly = true)
  Assistant assistantOf(String registeredClientId) {
    return Assistant.valueOf(
        jdbc.queryForObject(
            "SELECT assistant FROM assistant_client WHERE registered_client_id = ?",
            String.class,
            registeredClientId));
  }

  /** Records a call to {@code /mcp} with the token of {@code authorizationId}, now. */
  @Transactional
  void recordCall(String authorizationId) {
    jdbc.update(
        """
        INSERT INTO assistant_call (authorization_id, called_at) VALUES (?, ?)
        ON CONFLICT (authorization_id) DO UPDATE SET called_at = excluded.called_at
        """,
        authorizationId,
        Timestamp.from(clock.instant()));
  }
}
