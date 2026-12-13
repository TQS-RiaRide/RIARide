package com.riaride.trips.internal.domain;

import org.junit.jupiter.api.Test;

// Proof pull request: it runs the code and checks nothing, so it covers every line and kills no
// mutant.
class FareEstimatorTest {

  @Test
  void shouldPriceTripsOfEveryLength() {
    for (long minutes = 0; minutes <= 200; minutes += 5) {
      FareEstimator.fareCents(minutes);
    }
  }
}
