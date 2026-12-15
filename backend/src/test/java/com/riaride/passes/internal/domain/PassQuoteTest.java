package com.riaride.passes.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): the amounts quoted to a purchase key (review of #128). They are kept with
// the key, so a retry after a price change charges what the first attempt charged.
class PassQuoteTest {

  private static final UUID GUEST = UUID.fromString("5b7f0c2e-0d1a-4a7e-9a55-3c2d1e0f4a11");
  private static final String KEY = GUEST + ":purchase-7f3c2a";
  private static final Instant STAY_ENDS = Instant.parse("2026-12-03T00:00:00Z");
  private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");

  @Requirement("RIA-121")
  @Test
  void shouldQuoteThePassTypeAndAmountsOfThePass() {
    var pass = Pass.purchase(GUEST, new PassPrice(PassType.STAY, 2500, 5000), KEY, STAY_ENDS);

    var quote = PassQuote.of(pass, NOW);

    assertThat(quote.getId()).isEqualTo(pass.getId());
    assertThat(quote.getPassType()).isEqualTo(PassType.STAY);
    assertThat(quote.getPriceCents()).isEqualTo(2500);
    assertThat(quote.getDepositCents()).isEqualTo(5000);
    assertThat(quote.getQuotedAt()).isEqualTo(NOW);
    assertThat(quote.isNew()).isTrue();
  }

  // The quote is found by the key alone, before any pass is built.
  @Requirement("RIA-121")
  @Test
  void shouldFindTheQuoteOfAKeyByThePassIdTheKeyGives() {
    var pass = Pass.purchase(GUEST, new PassPrice(PassType.STAY, 2500, 5000), KEY, STAY_ENDS);

    assertThat(Pass.idFor(KEY)).isEqualTo(pass.getId());
  }

  // A pass bought again with the quote costs what the quote says, not the current price.
  @Requirement("RIA-121")
  @Test
  void shouldGiveBackTheQuotedPrice() {
    var pass = Pass.purchase(GUEST, new PassPrice(PassType.ONE_DAY, 1000, 5000), KEY, STAY_ENDS);
    var quote = PassQuote.of(pass, NOW);

    var price = quote.price();

    assertThat(price.getPassType()).isEqualTo(PassType.ONE_DAY);
    assertThat(price.getPriceCents()).isEqualTo(1000);
    assertThat(price.getDepositCents()).isEqualTo(5000);
  }

  @Requirement("RIA-121")
  @Test
  void shouldNeedAPassAndATime() {
    var pass = Pass.purchase(GUEST, new PassPrice(PassType.STAY, 2500, 5000), KEY, STAY_ENDS);

    assertThatThrownBy(() -> PassQuote.of(null, NOW)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> PassQuote.of(pass, null)).isInstanceOf(IllegalArgumentException.class);
  }

  @Requirement("RIA-121")
  @Test
  void shouldNoLongerBeNewOnceItIsStoredOrLoaded() {
    var pass = Pass.purchase(GUEST, new PassPrice(PassType.STAY, 2500, 5000), KEY, STAY_ENDS);
    var quote = PassQuote.of(pass, NOW);

    quote.markNotNew();

    assertThat(quote.isNew()).isFalse();
  }
}
