package io.github.aborgatin.familyapp;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.test.web.servlet.ResultActions;

/**
 * Test helpers for push (ticket #107), for tests in any package: a device's browser subscription
 * and the Member's Notifications switch, through the HTTP API.
 */
public final class PushDevices {

  /** A real P-256 point (uncompressed, 65 bytes), base64url. */
  public static final String P256DH =
      "BOpIBL_-gmK6UO5_nWwbtShTId4qzCcIjN7zQH2zqrdzn35vWekEuDeE-lbSdxbiWVc_QNJuYUSKvNisAEAkdgc";

  /** 16 random bytes, base64url. */
  public static final String AUTH = "8eDyX_uCN0XRhSbY5hs7Hg";

  private PushDevices() {}

  /** A browser's push subscription for {@code endpoint}, as JSON. */
  public static String subscription(String endpoint) {
    return """
        {"endpoint":"%s","expirationTime":null,"keys":{"p256dh":"%s","auth":"%s"}}
        """
        .formatted(endpoint, P256DH, AUTH);
  }

  /** Registers the device's subscription for the Member logged in on it. */
  public static ResultActions subscribe(Browser device, String endpoint) throws Exception {
    return device.postJson("/api/push/subscriptions", subscription(endpoint));
  }

  /** Switches the Notifications of the Member logged in on the device on or off. */
  public static void switchNotifications(Browser device, boolean on) throws Exception {
    device
        .patchJson("/api/members/me", "{\"notificationsEnabled\":" + on + "}")
        .andExpect(status().isOk());
  }
}
