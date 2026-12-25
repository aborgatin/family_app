package io.github.aborgatin.familyapp.family.member;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Production's password hashing, which the other tests replace with a cheaper one. */
class PasswordEncoderConfigTest {

  @Test
  void passwordsAreHashedWithBcryptAtItsFullCost() {
    PasswordEncoder encoder = new PasswordEncoderConfig().passwordEncoder();

    String hash = encoder.encode("secret123");

    assertThat(hash).startsWith("{bcrypt}$2a$10$");
    assertThat(encoder.matches("secret123", hash)).isTrue();
    assertThat(encoder.matches("secret124", hash)).isFalse();
  }
}
