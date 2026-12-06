package com.riaride.passes.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// Unit test (Surefire): the base price of a pass type, one for the whole hotel group (BR3). A hotel
// manager changes it (RIA-121) to a positive amount up to 500 EUR, which catches a price typed in
// euros where cents were meant; the deposit is not changed with it.
class PassPriceTest {

  @Requirement("RIA-52")
  @Test
  void shouldAcceptPositivePriceAndDeposit() {
    var price = new PassPrice(PassType.THREE_DAY, 1, 1);

    assertThat(price.getPriceCents()).isEqualTo(1);
    assertThat(price.getDepositCents()).isEqualTo(1);
  }

  @Requirement("RIA-52")
  @Test
  void shouldRejectZeroPrice() {
    assertThatThrownBy(() -> new PassPrice(PassType.STAY, 0, 5000))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldRejectZeroDeposit() {
    assertThatThrownBy(() -> new PassPrice(PassType.STAY, 2500, 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldRejectNegativeValuesWhenChanged() {
    var price = new PassPrice(PassType.STAY, 2500, 5000);

    assertThatThrownBy(() -> price.change(-1, 5000)).isInstanceOf(IllegalArgumentException.class);
  }

  @Requirement("RIA-121")
  @Test
  void shouldChangeThePriceAndKeepTheDeposit() {
    var price = new PassPrice(PassType.ONE_DAY, 1000, 5000);

    price.changePrice(1200);

    assertThat(price.getPriceCents()).isEqualTo(1200);
    assertThat(price.getDepositCents()).isEqualTo(5000);
  }

  // Boundaries: the smallest amount, 0.01 EUR, and the largest, 500.00 EUR.
  @Requirement("RIA-121")
  @ParameterizedTest
  @ValueSource(ints = {1, PassPrice.MAX_PRICE_CENTS})
  void shouldAcceptAPriceFromOneCentTo500Euros(int priceCents) {
    var price = new PassPrice(PassType.ONE_DAY, 1000, 5000);

    price.changePrice(priceCents);

    assertThat(price.getPriceCents()).isEqualTo(priceCents);
  }

  @Requirement("RIA-121")
  @ParameterizedTest
  @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, PassPrice.MAX_PRICE_CENTS + 1, Integer.MAX_VALUE})
  void shouldRefuseAPriceThatIsNotPositiveOrIsAbove500EurosAndKeepTheOldOne(int priceCents) {
    var price = new PassPrice(PassType.ONE_DAY, 1000, 5000);

    assertThatThrownBy(() -> price.changePrice(priceCents))
        .isInstanceOf(InvalidPassPriceException.class)
        .hasMessage("The price must be from 0.01 EUR to 500.00 EUR.")
        .extracting("field")
        .isEqualTo("priceCents");
    assertThat(price.getPriceCents()).isEqualTo(1000);
  }
}
