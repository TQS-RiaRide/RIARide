package com.riaride.passes.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.passes.internal.domain.InvalidPassPriceException;
import com.riaride.passes.internal.domain.PassPrice;
import com.riaride.passes.internal.domain.PassType;
import com.riaride.passes.internal.persistence.PassPriceRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): reading and changing the base pass prices (RIA-121, BR3). One price per
// pass type for every hotel of the group; a pass already bought keeps the price it was sold at,
// since it copies it at purchase (PassTest).
@ExtendWith(MockitoExtension.class)
class PassPriceServiceTest {

  @Mock private PassPriceRepository prices;

  private PassPriceService service;

  @BeforeEach
  void setUp() {
    service = new PassPriceService(prices);
  }

  // The order the guest chooses in: shortest pass first.
  @Requirement("RIA-121")
  @Test
  void shouldListThePricesInPassTypeOrder() {
    when(prices.findAll())
        .thenReturn(
            List.of(
                new PassPrice(PassType.STAY, 4000, 5000),
                new PassPrice(PassType.ONE_DAY, 1000, 5000),
                new PassPrice(PassType.THREE_DAY, 2500, 5000)));

    assertThat(service.prices())
        .extracting(PassPrice::getPassType)
        .containsExactly(PassType.ONE_DAY, PassType.THREE_DAY, PassType.STAY);
  }

  @Requirement("RIA-121")
  @Test
  void shouldSaveTheNewPriceOfAPassType() {
    when(prices.findById(PassType.ONE_DAY))
        .thenReturn(Optional.of(new PassPrice(PassType.ONE_DAY, 1000, 5000)));
    when(prices.save(any(PassPrice.class))).thenAnswer(saved -> saved.getArgument(0));

    var changed = service.changePrice(PassType.ONE_DAY, 1200);

    assertThat(changed.getPassType()).isEqualTo(PassType.ONE_DAY);
    assertThat(changed.getPriceCents()).isEqualTo(1200);
    assertThat(changed.getDepositCents()).isEqualTo(5000);
  }

  @Requirement("RIA-121")
  @Test
  void shouldSaveNothingWhenThePriceIsRefused() {
    when(prices.findById(PassType.ONE_DAY))
        .thenReturn(Optional.of(new PassPrice(PassType.ONE_DAY, 1000, 5000)));

    assertThatThrownBy(() -> service.changePrice(PassType.ONE_DAY, 0))
        .isInstanceOf(InvalidPassPriceException.class);
    verify(prices, never()).save(any(PassPrice.class));
  }

  // The three prices are seeded by the V4 migration, so a missing one is a broken database.
  @Requirement("RIA-121")
  @Test
  void shouldReportAPassTypeWhosePriceWasNeverSet() {
    when(prices.findById(PassType.THREE_DAY)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.changePrice(PassType.THREE_DAY, 2500))
        .isInstanceOf(PassPriceNotSetException.class);
  }
}
