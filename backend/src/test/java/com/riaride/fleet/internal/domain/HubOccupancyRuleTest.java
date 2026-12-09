package com.riaride.fleet.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.HubOccupancyLevel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// Unit test (Surefire): a hub is full when no slot is free (BR10), almost empty when at most 20 %
// of
// its capacity is docked, and normal otherwise (RIA-120).
@Requirement("RIA-120")
class HubOccupancyRuleTest {

  @ParameterizedTest
  @CsvSource({
    "10,10,FULL",
    "11,10,FULL",
    "9,10,NORMAL",
    "3,10,NORMAL",
    "2,10,ALMOST_EMPTY",
    "1,10,ALMOST_EMPTY",
    "0,10,ALMOST_EMPTY",
    "1,1,FULL",
    "0,1,ALMOST_EMPTY",
    "1,4,NORMAL",
    "1,5,ALMOST_EMPTY",
    "2,2,FULL"
  })
  void shouldClassifyOccupancyAtTheBoundaries(
      long dockedBikes, int capacity, HubOccupancyLevel expected) {
    assertThat(HubOccupancyRule.classify(dockedBikes, capacity)).isEqualTo(expected);
  }

  @Test
  void shouldRejectCapacityBelowOneOrNegativeDockedBikes() {
    assertThatThrownBy(() -> HubOccupancyRule.classify(0, 0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> HubOccupancyRule.classify(-1, 10))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
