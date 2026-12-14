package com.riaride.passes.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.GuestDirectory;
import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.domain.PassPrice;
import com.riaride.passes.internal.domain.PassQuote;
import com.riaride.passes.internal.domain.PassType;
import com.riaride.passes.internal.persistence.PassQuoteRepository;
import com.riaride.passes.internal.persistence.PassRepository;
import com.riaride.payments.PaymentLedger;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): a stay cancelled or checked out while a purchase is in progress (RIA-1147).
// The reservation reads the stay again, locked, before any card is charged.
@ExtendWith(MockitoExtension.class)
class PassBookStayTest {

  private static final UUID GUEST = UUID.fromString("5b7f0c2e-0d1a-4a7e-9a55-3c2d1e0f4a11");
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneId.of("Europe/Lisbon"));

  @Mock private PassRepository passes;
  @Mock private PassQuoteRepository quotes;
  @Mock private PaymentLedger ledger;
  @Mock private GuestDirectory guests;

  private PassBook book;
  private Pass pass;
  private PassQuote quote;

  @BeforeEach
  void setUp() {
    book = new PassBook(passes, quotes, ledger, guests, CLOCK);
    pass =
        Pass.purchase(
            GUEST,
            new PassPrice(PassType.STAY, 4000, 5000),
            GUEST + ":purchase-1",
            Instant.parse("2026-12-03T00:00:00Z"));
    quote = PassQuote.of(pass, CLOCK.instant());
  }

  @Requirement("RIA-1147")
  @Test
  void shouldRefuseTheReservationWhenTheStayEndedMeanwhile() {
    when(guests.holdCheckOut(GUEST)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> book.reserve(pass, quote)).isInstanceOf(NoActiveStayException.class);
    verifyNoInteractions(passes, quotes);
  }

  @Requirement("RIA-1147")
  @Test
  void shouldReserveThePassForTheShorterStayWhenTheGuestWasCheckedOutMeanwhile() {
    when(guests.holdCheckOut(GUEST)).thenReturn(Optional.of(LocalDate.of(2026, 11, 30)));

    book.reserve(pass, quote);

    assertThat(pass.getStayEndsAt()).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
    verify(passes).saveAndFlush(pass);
  }
}
