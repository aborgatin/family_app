package io.github.aborgatin.familyapp;

import java.util.Map;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Production's password hashing at bcrypt's lowest cost. Almost every test sets up two Members and
 * logs them in, three hashes that are slow on purpose: at production's cost they took most of the
 * suite's time. Algorithm and stored form are the same, so each side reads the other's hashes.
 */
final class QuickPasswords {

  static final PasswordEncoder ENCODER =
      new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(4)));

  private QuickPasswords() {}
}
