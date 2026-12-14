package com.riaride.accounts.internal.domain;

import java.security.SecureRandom;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The one-time password of a new account (RIA-1148), which the admin passes on and the user must
 * change at the first login. 20 characters from 57 (about 116 bits), leaving out those that are
 * misread when copied by hand (I, O, l, 0 and 1).
 */
public final class TemporaryPasswordGenerator {

  private static final String ALPHABET =
      "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
  private static final int LENGTH = 20;

  private final SecureRandom random;

  /** Creates the generator; the type makes sure the passwords cannot be predicted. */
  public TemporaryPasswordGenerator(SecureRandom random) {
    this.random = random;
  }

  /** A new password. */
  public String next() {
    return IntStream.range(0, LENGTH)
        .mapToObj(i -> String.valueOf(ALPHABET.charAt(random.nextInt(ALPHABET.length()))))
        .collect(Collectors.joining());
  }
}
