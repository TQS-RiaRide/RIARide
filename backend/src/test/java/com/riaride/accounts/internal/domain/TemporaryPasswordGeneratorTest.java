package com.riaride.accounts.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.security.SecureRandom;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): the temporary passwords of new accounts (RIA-1148).
class TemporaryPasswordGeneratorTest {

  private final TemporaryPasswordGenerator generator =
      new TemporaryPasswordGenerator(new SecureRandom());

  @Requirement("RIA-1148")
  @Test
  void shouldGenerate20CharactersThatCannotBeMisread() {
    var passwords = Stream.generate(generator::next).limit(200).toList();

    assertThat(passwords)
        .allSatisfy(password -> assertThat(password).matches("[A-HJ-NP-Za-km-z2-9]{20}"));
  }

  @Requirement("RIA-1148")
  @Test
  void shouldNotRepeatPasswords() {
    var passwords = Stream.generate(generator::next).limit(200).toList();

    assertThat(passwords).doesNotHaveDuplicates();
  }
}
