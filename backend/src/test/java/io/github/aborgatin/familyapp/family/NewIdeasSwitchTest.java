package io.github.aborgatin.familyapp.family;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The New Ideas switch «Новые идеи» (spec #189, ticket #195; renamed by #225): a field of the
 * Member's own profile, off by default, changed by the profile {@code PATCH} and returned with the
 * session, as the Notifications switch is.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class NewIdeasSwitchTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  Browser boris;

  @BeforeEach
  void bothMembersAreLoggedIn() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
  }

  @Test
  void theSwitchIsOffForEveryMember() throws Exception {
    anna.openApp().andExpect(jsonPath("$.member.developer").value(false));
    boris.openApp().andExpect(jsonPath("$.member.developer").value(false));
  }

  @Test
  void aMemberTurnsTheSwitchOnAndOffAndOnlyThatChanges() throws Exception {
    anna.patchJson("/api/members/me", "{\"developer\":true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.developer").value(true))
        .andExpect(jsonPath("$.notificationsEnabled").value(false))
        .andExpect(jsonPath("$.displayName").value("Анна"));
    anna.openApp().andExpect(jsonPath("$.member.developer").value(true));

    anna.patchJson("/api/members/me", "{\"notificationsEnabled\":true}")
        .andExpect(jsonPath("$.developer").value(true));

    anna.patchJson("/api/members/me", "{\"developer\":false}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.developer").value(false))
        .andExpect(jsonPath("$.notificationsEnabled").value(true));
    anna.openApp().andExpect(jsonPath("$.member.developer").value(false));
  }

  @Test
  void theSwitchIsEachMembersOwn() throws Exception {
    anna.patchJson("/api/members/me", "{\"developer\":true}").andExpect(status().isOk());

    boris.openApp().andExpect(jsonPath("$.member.developer").value(false));

    boris.patchJson("/api/members/me", "{\"developer\":true}").andExpect(status().isOk());
    boris.patchJson("/api/members/me", "{\"developer\":false}").andExpect(status().isOk());

    anna.openApp().andExpect(jsonPath("$.member.developer").value(true));
    boris.openApp().andExpect(jsonPath("$.member.developer").value(false));
  }

  @Test
  void theSwitchTakesOnlyTrueOrFalse() throws Exception {
    anna.patchJson("/api/members/me", "{\"developer\":\"yes\"}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("validation.failed"))
        .andExpect(
            jsonPath("$.params.errors[?(@.field=='developer')].code").value("value.invalid"));
    anna.patchJson("/api/members/me", "{\"developer\":null}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.params.errors[?(@.field=='developer')].code").value("required"));

    anna.openApp().andExpect(jsonPath("$.member.developer").value(false));
  }
}
