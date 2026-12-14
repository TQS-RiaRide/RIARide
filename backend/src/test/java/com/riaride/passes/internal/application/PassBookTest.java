package com.riaride.passes.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.GuestDirectory;
import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.domain.PassPrice;
import com.riaride.passes.internal.domain.PassQuote;
import com.riaride.passes.internal.domain.PassStatus;
import com.riaride.passes.internal.domain.PassType;
import com.riaride.passes.internal.persistence.PassQuoteRepository;
import com.riaride.passes.internal.persistence.PassRepository;
import com.riaride.payments.PaymentLedger;
import com.riaride.payments.PurchaseResult;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): the database steps of a purchase (RIA-52, RIA-121). The pass is stored
// pending, with its quote when the key is new; confirming marks it paid and records its payment
// together; releasing deletes it only while it is still pending.
@ExtendWith(MockitoExtension.class)
class PassBookTest {

  private static final UUID GUEST = UUID.fromString("5b7f0c2e-0d1a-4a7e-9a55-3c2d1e0f4a11");
  private static final String KEY = GUEST + ":purchase-1";
  private static final Instant STAY_ENDS = Instant.parse("2026-12-03T00:00:00Z");
  private static final LocalDate CHECK_OUT = LocalDate.parse("2026-12-02");
  private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
  private static final PurchaseResult PAID = new PurchaseResult("pi_1", "cus_1", "pm_1");

  @Mock private PassRepository passes;

  @Mock private PassQuoteRepository quotes;

  @Mock private PaymentLedger ledger;

  @Mock private GuestDirectory guests;

  private PassBook book;
  private Pass pass;

  @BeforeEach
  void setUp() {
    book = new PassBook(passes, quotes, ledger, guests, Clock.fixed(NOW, ZoneOffset.UTC));
    pass = Pass.purchase(GUEST, new PassPrice(PassType.STAY, 2500, 5000), KEY, STAY_ENDS);
  }

  @Requirement("RIA-121")
  @Test
  void shouldStoreTheQuoteBeforeThePassWhenTheKeyIsNew() {
    var quote = PassQuote.of(pass, NOW);
    when(guests.holdCheckOut(GUEST)).thenReturn(Optional.of(CHECK_OUT));

    book.reserve(pass, quote);

    var order = inOrder(quotes, passes);
    order.verify(quotes).saveAndFlush(quote);
    order.verify(passes).saveAndFlush(pass);
  }

  @Requirement("RIA-121")
  @Test
  void shouldKeepTheQuoteAlreadyStoredOnARetry() {
    // A quote loaded from the database is not new; the entity marks itself so inside its package.
    var quote = mock(PassQuote.class);
    when(quote.isNew()).thenReturn(false);
    when(guests.holdCheckOut(GUEST)).thenReturn(Optional.of(CHECK_OUT));

    book.reserve(pass, quote);

    verify(quotes, never()).saveAndFlush(quote);
    verify(passes).saveAndFlush(pass);
  }

  // RIA-1147: the stay is read again when the pass is stored.
  @Requirement("RIA-1147")
  @Test
  void shouldEndThePassAtTheStayCheckOutWhenTheStayWasShortened() {
    var quote = mock(PassQuote.class);
    when(quote.isNew()).thenReturn(false);
    when(guests.holdCheckOut(GUEST)).thenReturn(Optional.of(LocalDate.parse("2026-12-01")));

    book.reserve(pass, quote);

    assertThat(pass.getStayEndsAt()).isEqualTo(Instant.parse("2026-12-02T00:00:00Z"));
  }

  @Requirement("RIA-1147")
  @Test
  void shouldRefuseToReserveWhenTheStayHasEndedOrWasCancelled() {
    var quote = mock(PassQuote.class);
    when(guests.holdCheckOut(GUEST)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> book.reserve(pass, quote)).isInstanceOf(NoActiveStayException.class);
    verifyNoInteractions(quotes, passes);
  }

  @Requirement("RIA-52")
  @Test
  void shouldMarkThePassPaidAndRecordItsPaymentTogether() {
    var stored = Pass.purchase(GUEST, new PassPrice(PassType.STAY, 2500, 5000), KEY, STAY_ENDS);
    when(passes.findByIdForUpdate(pass.getId())).thenReturn(Optional.of(stored));

    var alreadyPaid = book.confirm(pass, KEY, PAID);

    assertThat(alreadyPaid).isEmpty();
    assertThat(stored.getStatus()).isEqualTo(PassStatus.INACTIVE);
    assertThat(pass.getStatus()).isEqualTo(PassStatus.INACTIVE);
    verify(passes).saveAndFlush(stored);
    verify(ledger).recordPurchase(stored.getId(), KEY, stored.amountToCharge(), PAID);
  }

  @Requirement("RIA-52")
  @Test
  void shouldRefuseToConfirmAReservationThatIsGone() {
    when(passes.findByIdForUpdate(pass.getId())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> book.confirm(pass, KEY, PAID))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("No reserved pass");
    verifyNoInteractions(ledger);
  }

  @Requirement("RIA-52")
  @Test
  void shouldDeleteOnlyAPendingReservationWhenReleasing() {
    book.releasePending(pass);

    verify(passes).deleteByIdAndStatus(pass.getId(), PassStatus.PENDING);
  }

  // RIA-174: the reconciliation job or a concurrent request with the same key got there first.
  @Requirement("RIA-174")
  @Test
  void shouldReturnAPassThatIsAlreadyPaidWithoutRecordingASecondPayment() {
    var stored = paidPass();
    when(passes.findByIdForUpdate(pass.getId())).thenReturn(Optional.of(stored));

    var result = book.confirm(pass, KEY, PAID);

    assertThat(result).containsSame(stored);
    verify(passes, never()).saveAndFlush(stored);
    verifyNoInteractions(ledger);
  }

  @Requirement("RIA-174")
  @Test
  void shouldConfirmAPurchaseLeftPendingUnderItsOwnPaymentKey() {
    var stored = Pass.purchase(GUEST, new PassPrice(PassType.STAY, 2500, 5000), KEY, STAY_ENDS);
    when(passes.findByIdForUpdate(stored.getId())).thenReturn(Optional.of(stored));

    var confirmed = book.confirmLeftPending(stored.getId(), PAID);

    assertThat(confirmed).isTrue();
    assertThat(stored.getStatus()).isEqualTo(PassStatus.INACTIVE);
    verify(passes).saveAndFlush(stored);
    verify(ledger)
        .recordPurchase(
            stored.getId(), "reconciled:" + stored.getId(), stored.amountToCharge(), PAID);
  }

  @Requirement("RIA-174")
  @Test
  void shouldNotConfirmALeftPendingPurchaseThatIsPaidOrGone() {
    var paid = paidPass();
    when(passes.findByIdForUpdate(paid.getId())).thenReturn(Optional.of(paid));
    var gone = UUID.fromString("0f1e2d3c-4b5a-4968-8776-655443322110");
    when(passes.findByIdForUpdate(gone)).thenReturn(Optional.empty());

    assertThat(book.confirmLeftPending(paid.getId(), PAID)).isFalse();
    assertThat(book.confirmLeftPending(gone, PAID)).isFalse();
    verifyNoInteractions(ledger);
  }

  @Requirement("RIA-174")
  @Test
  void shouldReportWhetherALeftPendingReservationWasReleased() {
    var id = pass.getId();
    when(passes.deleteByIdAndStatus(id, PassStatus.PENDING)).thenReturn(1L, 0L);

    assertThat(book.releaseLeftPending(id)).isTrue();
    assertThat(book.releaseLeftPending(id)).isFalse();
  }

  private Pass paidPass() {
    var paid = Pass.purchase(GUEST, new PassPrice(PassType.STAY, 2500, 5000), KEY, STAY_ENDS);
    paid.confirmPayment();
    return paid;
  }
}
