package io.github.aborgatin.familyapp.mcp.oauth;

import io.github.aborgatin.familyapp.family.PasswordResetCompleted;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ends a Member's Assistant connections (spec #167 "Ending a connection"). Settings «Отключить»
 * ends all of one Assistant's: every client of it, on every device. A Password reset ends all of
 * them in the reset's own transaction (the event is published inside it and this listener runs
 * synchronously), so the reset and the revocation commit or fail together. Logout ends none, as it
 * ends no other session either. Deleting the authorizations is enough: tokens are looked up in that
 * table on every request, and refreshing a deleted one is {@code invalid_grant}. The Member's
 * consents go too, so connecting again asks again.
 */
@Component
class ConnectionsEnd {

  private final JdbcTemplate jdbc;

  ConnectionsEnd(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** Settings «Отключить»: every authorization and consent of the Member for this Assistant. */
  @Transactional
  void disconnect(UUID memberId, Assistant assistant) {
    String member = memberId.toString();
    String ofAssistant =
        " AND registered_client_id IN"
            + " (SELECT registered_client_id FROM assistant_client WHERE assistant = ?)";
    jdbc.update(
        "DELETE FROM oauth2_authorization WHERE principal_name = ?" + ofAssistant,
        member,
        assistant.name());
    jdbc.update(
        "DELETE FROM oauth2_authorization_consent WHERE principal_name = ?" + ofAssistant,
        member,
        assistant.name());
  }

  @EventListener
  void passwordReset(PasswordResetCompleted reset) {
    String member = reset.memberId().toString();
    jdbc.update("DELETE FROM oauth2_authorization WHERE principal_name = ?", member);
    jdbc.update("DELETE FROM oauth2_authorization_consent WHERE principal_name = ?", member);
  }
}
