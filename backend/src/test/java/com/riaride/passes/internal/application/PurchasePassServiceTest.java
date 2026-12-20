package com.riaride.passes.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.ActiveGuest;
import com.riaride.accounts.GuestDirectory;
import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.domain.PassPrice;
import com.riaride.passes.internal.domain.PassQuote;
import com.riaride.passes.internal.domain.PassStatus;
import com.riaride.passes.internal.domain.PassType;
import com.riaride.passes.internal.persistence.PassPriceRepository;
import com.riaride.passes.internal.persistence.PassQuoteRepository;
import com.riaride.passes.internal.persistence.PassRepository;
import com.riaride.payments.PaymentGateway;
import com.riaride.payments.PaymentLedger;
import com.riaride.payments.PermanentPaymentException;
import com.riaride.payments.PurchaseRequest;
import com.riaride.payments.PurchaseResult;
import com.riaride.payments.RecordedPurchase;
import com.riaride.payments.RefundRequest;
import com.riaride.payments.RefundResult;
import com.riaride.payments.TransientPaymentException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

// Unit test (Surefire): buying a pass checks the stay (BR1) and the open pass, reserves the pass
// before charging, charges the price and deposit once (BR3, BR5), and leaves no charge without a
// pass: a failed payment releases the reservation, and a failed store after the charge refunds it.
@ExtendWith(MockitoExtension.class)
class PurchasePassServiceTest {

  private static final String KEYCLOAK_ID = "8d1f7c52-3c1e-4a8e-9b0e-2f4f6d7a9c11";
  private static final UUID GUEST = UUID.fromString("5b7f0c2e-0d1a-4a7e-9a55-3c2d1e0f4a11");
  private static final ActiveGuest ACTIVE_GUEST =
      new ActiveGuest(
          GUEST,
          UUID.randomUUID(),
          UUID.fromString("00000000-0000-0000-0000-000000000001"),
          LocalDate.of(2026, 12, 2));
  // Check-out on 2 December: the stay ends at midnight in Vila Ria, UTC+0 in winter (RIA-87).
  private static final Instant STAY_ENDS = Instant.parse("2026-12-03T00:00:00Z");
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneId.of("Europe/Lisbon"));
  private static final String KEY = "purchase-7f3c2a";
  private static final String SCOPED_KEY = GUEST + ":" + KEY;
  private static final PurchaseResult PAID =
      new PurchaseResult("pi_purchase", "cus_rita", "pm_saved_card");

  @Mock private GuestDirectory guests;

  @Mock private PassPriceRepository prices;

  @Mock private PassRepository passes;

  @Mock private PaymentGateway gateway;

  @Mock private PaymentLedger ledger;

  @Mock private PassBook book;

  @Mock private PassQuoteRepository quotes;

  private PurchasePassService service;

  @BeforeEach
  void setUp() {
    service = new PurchasePassService(guests, prices, quotes, passes, gateway, ledger, book, CLOCK);
  }

  private static PurchasePassCommand buy(PassType type) {
    return new PurchasePassCommand(KEYCLOAK_ID, type, "pm_card_visa", KEY, null);
  }

  private static PurchasePassCommand buyShowing(PassType type, long shownTotalCents) {
    return new PurchasePassCommand(KEYCLOAK_ID, type, "pm_card_visa", KEY, shownTotalCents);
  }

  private static Pass quotedPass(int priceCents, int depositCents) {
    return Pass.purchase(
        GUEST, new PassPrice(PassType.STAY, priceCents, depositCents), SCOPED_KEY, STAY_ENDS);
  }

  private void givenGuestCanBuy(PassType type, int priceCents, int depositCents) {
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(ledger.findPurchase(SCOPED_KEY)).thenReturn(Optional.empty());
    when(guests.findActiveGuest(KEYCLOAK_ID)).thenReturn(Optional.of(ACTIVE_GUEST));
    when(prices.findById(type))
        .thenReturn(Optional.of(new PassPrice(type, priceCents, depositCents)));
    when(passes.existsByGuestIdAndStatusIn(GUEST, PassStatus.OPEN)).thenReturn(false);
  }

  private void givenActiveGuestWithoutRecordedPurchase() {
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(ledger.findPurchase(SCOPED_KEY)).thenReturn(Optional.empty());
    when(guests.findActiveGuest(KEYCLOAK_ID)).thenReturn(Optional.of(ACTIVE_GUEST));
  }

  // A concurrent request with the same key already confirmed the pass: this request's confirm
  // fails, but the purchase is recorded, so it returns that pass and refunds nothing (review of
  // #36).
  @Requirement("RIA-52")
  @Test
  void shouldReturnThePassAndNotRefundWhenTheSameKeyWasConfirmedConcurrently() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    when(gateway.purchase(any())).thenReturn(PAID);
    doThrow(new IllegalStateException("Only a pending pass can be confirmed"))
        .when(book)
        .confirm(any(Pass.class), any(), any());
    var confirmed =
        Pass.purchase(GUEST, new PassPrice(PassType.STAY, 2500, 5000), SCOPED_KEY, STAY_ENDS);
    when(ledger.findPurchase(SCOPED_KEY))
        .thenReturn(
            Optional.empty(), Optional.of(new RecordedPurchase(confirmed.getId(), "pi_purchase")));
    when(passes.findById(confirmed.getId())).thenReturn(Optional.empty(), Optional.of(confirmed));

    var pass = service.purchase(buy(PassType.STAY));

    assertThat(pass).isSameAs(confirmed);
    verify(gateway, never()).refund(any());
    verify(book, never()).releasePending(any());
  }

  // A request that found the reservation already there (a retry while the first request runs)
  // did not create it, so it must not release it when its own payment attempt fails.
  @Requirement("RIA-52")
  @Test
  void shouldNotReleaseAReservationThatAnotherRequestCreated() {
    var reserved =
        Pass.purchase(GUEST, new PassPrice(PassType.STAY, 2500, 5000), SCOPED_KEY, STAY_ENDS);
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(ledger.findPurchase(SCOPED_KEY)).thenReturn(Optional.empty());
    when(guests.findActiveGuest(KEYCLOAK_ID)).thenReturn(Optional.of(ACTIVE_GUEST));
    when(passes.findById(reserved.getId())).thenReturn(Optional.of(reserved));
    var inProgress =
        new TransientPaymentException("idempotency_key_in_use", "Stripe request failed", null);
    when(gateway.purchase(any())).thenThrow(inProgress);
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command)).isSameAs(inProgress);
    verify(book, never()).reserve(any(), any());
    verify(book, never()).releasePending(any());
  }

  @Requirement("RIA-52")
  @Test
  void shouldReserveThenChargeOnceThenConfirmTheInactivePass() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    var request = ArgumentCaptor.forClass(PurchaseRequest.class);
    when(gateway.purchase(request.capture())).thenReturn(PAID);

    var pass = service.purchase(buy(PassType.STAY));

    var order = inOrder(book, gateway);
    order.verify(book).reserve(eq(pass), any());
    order.verify(gateway).purchase(any());
    order.verify(book).confirm(pass, SCOPED_KEY, PAID);
    assertThat(request.getValue().amount().cents()).isEqualTo(7500);
    assertThat(request.getValue().paymentMethod()).isEqualTo("pm_card_visa");
    assertThat(request.getValue().idempotencyKey()).isEqualTo(SCOPED_KEY);
    assertThat(request.getValue().reference()).isEqualTo("pass-" + pass.getId());
  }

  // The pass keeps the end of the stay, so it never runs past check-out (RIA-87): the end of the
  // check-out day in Vila Ria (Product Owner decision).
  @Requirement("RIA-87")
  @Test
  void shouldEndThePassNoLaterThanTheEndOfTheCheckOutDayInVilaRia() {
    givenGuestCanBuy(PassType.ONE_DAY, 1000, 5000);
    when(gateway.purchase(any())).thenReturn(PAID);

    var pass = service.purchase(buy(PassType.ONE_DAY));

    assertThat(pass.getStayEndsAt()).isEqualTo(STAY_ENDS);
  }

  // In summer Vila Ria is UTC+1, so midnight after a 15 July check-out is 23:00 UTC that day.
  @Requirement("RIA-87")
  @Test
  void shouldTakeSummerTimeIntoAccountForTheEndOfTheStay() {
    var summerStay =
        new ActiveGuest(
            GUEST,
            UUID.randomUUID(),
            UUID.fromString("00000000-0000-0000-0000-000000000001"),
            LocalDate.of(2027, 7, 15));
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(ledger.findPurchase(SCOPED_KEY)).thenReturn(Optional.empty());
    when(guests.findActiveGuest(KEYCLOAK_ID)).thenReturn(Optional.of(summerStay));
    when(prices.findById(PassType.STAY))
        .thenReturn(Optional.of(new PassPrice(PassType.STAY, 4000, 5000)));
    when(passes.existsByGuestIdAndStatusIn(GUEST, PassStatus.OPEN)).thenReturn(false);
    when(gateway.purchase(any())).thenReturn(PAID);

    var pass = service.purchase(buy(PassType.STAY));

    assertThat(pass.getStayEndsAt()).isEqualTo(Instant.parse("2027-07-15T23:00:00Z"));
  }

  // Vila Ria's clocks change on the last Sunday of March (to UTC+1) and of October (back to UTC+0),
  // so the midnight after a check-out day is never a fixed offset from UTC.
  @Requirement("RIA-87")
  @ParameterizedTest(name = "check-out {0} ends the stay at {1}")
  @CsvSource({
    "2027-03-27, 2027-03-28T00:00:00Z", // winter time
    "2027-03-28, 2027-03-28T23:00:00Z", // the day the clocks go forward: 23 hours long
    "2027-10-30, 2027-10-30T23:00:00Z", // still summer time
    "2027-10-31, 2027-11-01T00:00:00Z" // the day the clocks go back: 25 hours long
  })
  void shouldEndTheStayAtMidnightAcrossTheClockChanges(String checkOut, String endsAt) {
    var stay =
        new ActiveGuest(
            GUEST,
            UUID.randomUUID(),
            UUID.fromString("00000000-0000-0000-0000-000000000001"),
            LocalDate.parse(checkOut));
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(ledger.findPurchase(SCOPED_KEY)).thenReturn(Optional.empty());
    when(guests.findActiveGuest(KEYCLOAK_ID)).thenReturn(Optional.of(stay));
    when(prices.findById(PassType.STAY))
        .thenReturn(Optional.of(new PassPrice(PassType.STAY, 4000, 5000)));
    when(passes.existsByGuestIdAndStatusIn(GUEST, PassStatus.OPEN)).thenReturn(false);
    when(gateway.purchase(any())).thenReturn(PAID);

    var pass = service.purchase(buy(PassType.STAY));

    assertThat(pass.getStayEndsAt()).isEqualTo(Instant.parse(endsAt));
  }

  @Requirement("RIA-52")
  @Test
  void shouldUseTheBasePriceOfTheChosenType() {
    givenGuestCanBuy(PassType.ONE_DAY, 1000, 5000);
    var request = ArgumentCaptor.forClass(PurchaseRequest.class);
    when(gateway.purchase(request.capture())).thenReturn(PAID);

    var pass = service.purchase(buy(PassType.ONE_DAY));

    assertThat(pass.getPassType()).isEqualTo(PassType.ONE_DAY);
    assertThat(request.getValue().amount().cents()).isEqualTo(6000);
  }

  @Requirement("RIA-52")
  @Test
  void shouldRefuseAUserWhoIsNotAGuest() {
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.empty());
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command)).isInstanceOf(NoActiveStayException.class);
    verifyNoInteractions(gateway, book, ledger);
  }

  // BR1: only guests with an active stay can buy a pass.
  @Requirement("RIA-52")
  @Test
  void shouldRefuseAGuestWithoutActiveStay() {
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(ledger.findPurchase(SCOPED_KEY)).thenReturn(Optional.empty());
    when(guests.findActiveGuest(KEYCLOAK_ID)).thenReturn(Optional.empty());
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command)).isInstanceOf(NoActiveStayException.class);
    verifyNoInteractions(gateway, book);
  }

  // Product Owner decision: one open pass per guest.
  @Requirement("RIA-52")
  @Test
  void shouldRefuseAGuestWhoAlreadyHasAnOpenPass() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    when(passes.existsByGuestIdAndStatusIn(GUEST, PassStatus.OPEN)).thenReturn(true);
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command))
        .isInstanceOf(PassAlreadyOpenException.class);
    verifyNoInteractions(gateway, book);
  }

  // Two purchases at once with different keys: the reservation of the second one hits the
  // one-open-pass index before its card is charged.
  @Requirement("RIA-52")
  @Test
  void shouldRefuseWithoutChargingWhenAConcurrentPurchaseReservedFirst() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    doThrow(new DataIntegrityViolationException("uq_pass_open_per_guest"))
        .when(book)
        .reserve(any(Pass.class), any());
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command))
        .isInstanceOf(PassAlreadyOpenException.class);
    verifyNoInteractions(gateway);
  }

  @Requirement("RIA-52")
  @Test
  void shouldReleaseTheReservationWhenTheCardIsDeclined() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    var declined = new PermanentPaymentException("card_declined", "Stripe request failed", null);
    when(gateway.purchase(any())).thenThrow(declined);
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command)).isSameAs(declined);
    verify(book).releasePending(any(Pass.class));
    verify(book, never()).confirm(any(), any(), any());
  }

  @Requirement("RIA-52")
  @Test
  void shouldReleaseTheReservationWhenThePaymentFailsTransiently() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    var timeout = new TransientPaymentException("network_error", "Stripe request failed", null);
    when(gateway.purchase(any())).thenThrow(timeout);
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command)).isSameAs(timeout);
    verify(book).releasePending(any(Pass.class));
  }

  // The card was charged but the pass could not be stored: refund it, so no charge is left
  // without a pass.
  @Requirement("RIA-52")
  @Test
  void shouldRefundTheChargeWhenThePassCannotBeStoredAfterwards() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    when(gateway.purchase(any())).thenReturn(PAID);
    var failure = new IllegalStateException("database down");
    doThrow(failure).when(book).confirm(any(Pass.class), any(), any());
    var refund = ArgumentCaptor.forClass(RefundRequest.class);
    when(gateway.refund(refund.capture())).thenReturn(new RefundResult("re_1", false));
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command))
        .isInstanceOf(PassNotCreatedException.class)
        .hasCause(failure);
    assertThat(refund.getValue().paymentRef()).isEqualTo("pi_purchase");
    assertThat(refund.getValue().amount().cents()).isEqualTo(7500);
    assertThat(refund.getValue().idempotencyKey()).isEqualTo(SCOPED_KEY + ":refund");
  }

  // The request that reserved the pass releases it after the refund, so the guest can buy again.
  @Requirement("RIA-52")
  @Test
  void shouldReleaseItsReservationWhenThePassCannotBeStoredAfterwards() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    when(gateway.purchase(any())).thenReturn(PAID);
    doThrow(new IllegalStateException("database down"))
        .when(book)
        .confirm(any(Pass.class), any(), any());
    when(gateway.refund(any())).thenReturn(new RefundResult("re_1", false));
    var reserved = ArgumentCaptor.forClass(Pass.class);
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command)).isInstanceOf(PassNotCreatedException.class);

    verify(book).reserve(reserved.capture(), any());
    verify(book).releasePending(reserved.getValue());
  }

  @Requirement("RIA-52")
  @Test
  void shouldKeepTheOriginalErrorWhenTheRefundAlsoFails() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    when(gateway.purchase(any())).thenReturn(PAID);
    var failure = new IllegalStateException("database down");
    doThrow(failure).when(book).confirm(any(Pass.class), any(), any());
    var refundFailure =
        new TransientPaymentException("network_error", "Stripe request failed", null);
    when(gateway.refund(any())).thenThrow(refundFailure);
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command))
        .isInstanceOf(PassNotCreatedException.class)
        .hasCause(failure)
        .satisfies(thrown -> assertThat(thrown.getSuppressed()).containsExactly(refundFailure));
  }

  @Requirement("RIA-52")
  @Test
  void shouldRefuseWhenTheTypeHasNoBasePrice() {
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(ledger.findPurchase(SCOPED_KEY)).thenReturn(Optional.empty());
    when(guests.findActiveGuest(KEYCLOAK_ID)).thenReturn(Optional.of(ACTIVE_GUEST));
    when(prices.findById(PassType.THREE_DAY)).thenReturn(Optional.empty());
    var command = buy(PassType.THREE_DAY);

    assertThatThrownBy(() -> service.purchase(command))
        .isInstanceOf(PassPriceNotSetException.class);
    verifyNoInteractions(gateway, book);
  }

  // The same key never charges twice, and a replay works even if the stay has ended since.
  @Requirement("RIA-52")
  @Test
  void shouldReturnThePassAlreadyBoughtWithTheSameKeyWithoutChargingAgain() {
    var existing =
        Pass.purchase(GUEST, new PassPrice(PassType.STAY, 2500, 5000), SCOPED_KEY, STAY_ENDS);
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(ledger.findPurchase(SCOPED_KEY))
        .thenReturn(Optional.of(new RecordedPurchase(existing.getId(), "pi_purchase")));
    when(passes.findById(existing.getId())).thenReturn(Optional.of(existing));

    var pass = service.purchase(buy(PassType.STAY));

    assertThat(pass).isSameAs(existing);
    verify(guests, never()).findActiveGuest(any());
    verifyNoInteractions(gateway, book);
  }

  // Keys are scoped by guest, so another guest's key can neither be replayed nor detected.
  @Requirement("RIA-52")
  @Test
  void shouldLookUpTheKeyScopedToTheGuest() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    when(gateway.purchase(any())).thenReturn(PAID);

    service.purchase(buy(PassType.STAY));

    verify(ledger).findPurchase(SCOPED_KEY);
  }

  @Requirement("RIA-52")
  @Test
  void shouldRefuseTheSameKeyForADifferentPassType() {
    var existing =
        Pass.purchase(GUEST, new PassPrice(PassType.STAY, 2500, 5000), SCOPED_KEY, STAY_ENDS);
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(ledger.findPurchase(SCOPED_KEY))
        .thenReturn(Optional.of(new RecordedPurchase(existing.getId(), "pi_purchase")));
    when(passes.findById(existing.getId())).thenReturn(Optional.of(existing));
    var command = buy(PassType.ONE_DAY);

    assertThatThrownBy(() -> service.purchase(command))
        .isInstanceOf(IdempotencyKeyReusedException.class);
    verifyNoInteractions(gateway, book);
  }

  // Review of #128: a manager changed the price between a purchase whose outcome was unknown (a
  // 503 that released the reservation) and its retry. The retry must send the provider the same
  // amount with the same key, or the provider refuses it and the guest is charged again with a new
  // key: it charges the amounts quoted when the key was first used, not the current price.
  @Requirement("RIA-121")
  @Test
  void shouldChargeTheQuotedAmountWhenARetryComesAfterAPriceChange() {
    givenActiveGuestWithoutRecordedPurchase();
    when(passes.existsByGuestIdAndStatusIn(GUEST, PassStatus.OPEN)).thenReturn(false);
    var quote = PassQuote.of(quotedPass(2500, 5000), CLOCK.instant());
    when(quotes.findById(quote.getId())).thenReturn(Optional.of(quote));
    var request = ArgumentCaptor.forClass(PurchaseRequest.class);
    when(gateway.purchase(request.capture())).thenReturn(PAID);

    var pass = service.purchase(buy(PassType.STAY));

    assertThat(request.getValue().amount().cents()).isEqualTo(7500);
    assertThat(request.getValue().idempotencyKey()).isEqualTo(SCOPED_KEY);
    assertThat(pass.getPriceCents()).isEqualTo(2500);
    verify(book).reserve(pass, quote);
    // A price changed since the key was first used is not read.
    verifyNoInteractions(prices);
  }

  // Review of #128: a pending reservation left by a request that died after charging is retried
  // with the amounts stored on it, whatever the price is now.
  @Requirement("RIA-121")
  @Test
  void shouldChargeTheAmountsOfThePendingPassWhenRetryingItAfterAPriceChange() {
    givenActiveGuestWithoutRecordedPurchase();
    var pending = quotedPass(2500, 5000);
    when(passes.findById(pending.getId())).thenReturn(Optional.of(pending));
    var request = ArgumentCaptor.forClass(PurchaseRequest.class);
    when(gateway.purchase(request.capture())).thenReturn(PAID);

    var pass = service.purchase(buy(PassType.STAY));

    assertThat(pass).isSameAs(pending);
    assertThat(request.getValue().amount().cents()).isEqualTo(7500);
    verify(book, never()).reserve(any(), any());
    verify(book).confirm(pending, SCOPED_KEY, PAID);
    // A price changed since the key was first used is not read.
    verifyNoInteractions(prices);
  }

  // Review of #192: a retry finds the reservation still pending and charges it with the same key,
  // while the reconciliation job (RIA-174) confirms the pass with that same payment. The pass is
  // already paid when the retry confirms it: it is returned, and the charge is not refunded.
  @Requirement("RIA-174")
  @Test
  void shouldKeepThePaymentWhenTheJobConfirmedThePassWhileTheRetryWasCharging() {
    givenActiveGuestWithoutRecordedPurchase();
    var pending = quotedPass(2500, 5000);
    when(passes.findById(pending.getId())).thenReturn(Optional.of(pending));
    when(gateway.purchase(any())).thenReturn(PAID);
    var paidByTheJob = quotedPass(2500, 5000);
    paidByTheJob.confirmPayment();
    when(book.confirm(pending, SCOPED_KEY, PAID)).thenReturn(Optional.of(paidByTheJob));

    var pass = service.purchase(buy(PassType.STAY));

    assertThat(pass).isSameAs(paidByTheJob);
    verify(gateway, never()).refund(any());
    verify(book, never()).releasePending(any());
  }

  // The first use of a key quotes the current price and stores the quote with the reservation.
  @Requirement("RIA-121")
  @Test
  void shouldQuoteTheCurrentPriceWhenTheKeyIsNew() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    when(gateway.purchase(any())).thenReturn(PAID);
    var quote = ArgumentCaptor.forClass(PassQuote.class);

    var pass = service.purchase(buy(PassType.STAY));

    verify(book).reserve(eq(pass), quote.capture());
    assertThat(quote.getValue().getId()).isEqualTo(pass.getId());
    assertThat(quote.getValue().getPassType()).isEqualTo(PassType.STAY);
    assertThat(quote.getValue().getPriceCents()).isEqualTo(2500);
    assertThat(quote.getValue().getDepositCents()).isEqualTo(5000);
  }

  @Requirement("RIA-121")
  @Test
  void shouldRefuseAQuotedKeyForADifferentPassType() {
    givenActiveGuestWithoutRecordedPurchase();
    var quote = PassQuote.of(quotedPass(2500, 5000), CLOCK.instant());
    when(quotes.findById(quote.getId())).thenReturn(Optional.of(quote));
    var command = buy(PassType.ONE_DAY);

    assertThatThrownBy(() -> service.purchase(command))
        .isInstanceOf(IdempotencyKeyReusedException.class);
    verifyNoInteractions(gateway, book);
    // A price changed since the key was first used is not read.
    verifyNoInteractions(prices);
  }

  // Review of #128: the guest is charged only the total they were shown. A price changed since
  // the page loaded refuses the purchase before anything is reserved or charged.
  @Requirement("RIA-121")
  @Test
  void shouldRefuseWithoutChargingWhenTheShownTotalIsNotTheCurrentPrice() {
    givenActiveGuestWithoutRecordedPurchase();
    when(prices.findById(PassType.STAY))
        .thenReturn(Optional.of(new PassPrice(PassType.STAY, 3000, 5000)));
    var command = buyShowing(PassType.STAY, 7500);

    assertThatThrownBy(() -> service.purchase(command))
        .isInstanceOf(PassPriceChangedException.class);
    verifyNoInteractions(gateway, book);
  }

  @Requirement("RIA-121")
  @Test
  void shouldChargeWhenTheShownTotalIsTheCurrentPrice() {
    givenGuestCanBuy(PassType.STAY, 3000, 5000);
    when(gateway.purchase(any())).thenReturn(PAID);

    var pass = service.purchase(buyShowing(PassType.STAY, 8000));

    assertThat(pass.amountToCharge().cents()).isEqualTo(8000);
  }

  // A retry with a quoted key may have charged already: it keeps the quote even if the page now
  // shows another total, because refusing it would send the guest to a new key and a second
  // charge.
  @Requirement("RIA-121")
  @Test
  void shouldKeepTheQuoteOnARetryEvenIfTheShownTotalChanged() {
    givenActiveGuestWithoutRecordedPurchase();
    when(passes.existsByGuestIdAndStatusIn(GUEST, PassStatus.OPEN)).thenReturn(false);
    var quote = PassQuote.of(quotedPass(2500, 5000), CLOCK.instant());
    when(quotes.findById(quote.getId())).thenReturn(Optional.of(quote));
    var request = ArgumentCaptor.forClass(PurchaseRequest.class);
    when(gateway.purchase(request.capture())).thenReturn(PAID);

    service.purchase(buyShowing(PassType.STAY, 8000));

    assertThat(request.getValue().amount().cents()).isEqualTo(7500);
    // A price changed since the key was first used is not read.
    verifyNoInteractions(prices);
  }

  @Requirement("RIA-52")
  @Test
  void shouldFailLoudlyWhenARecordedPurchaseHasNoPass() {
    var missing = UUID.randomUUID();
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(ledger.findPurchase(SCOPED_KEY))
        .thenReturn(Optional.of(new RecordedPurchase(missing, "pi_purchase")));
    when(passes.findById(missing)).thenReturn(Optional.empty());
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("A recorded purchase has no pass");
    verifyNoInteractions(gateway, book);
  }

  // A pass under the key that is no longer pending is not charged again as if it were a retry: the
  // guest holds an open pass, so the purchase is refused before the gateway is called.
  @Requirement("RIA-52")
  @Test
  void shouldRefuseWithoutChargingWhenThePassUnderTheKeyIsNoLongerPending() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    var paid = quotedPass(2500, 5000);
    paid.confirmPayment();
    when(passes.findById(paid.getId())).thenReturn(Optional.of(paid));
    when(passes.existsByGuestIdAndStatusIn(GUEST, PassStatus.OPEN)).thenReturn(true);
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command))
        .isInstanceOf(PassAlreadyOpenException.class);
    verifyNoInteractions(gateway);
  }

  @Requirement("RIA-52")
  @Test
  void shouldKeepTheOriginalErrorWhenReleasingTheReservationAlsoFails() {
    givenGuestCanBuy(PassType.STAY, 2500, 5000);
    when(gateway.purchase(any())).thenReturn(PAID);
    var failure = new IllegalStateException("database down");
    doThrow(failure).when(book).confirm(any(Pass.class), any(), any());
    when(gateway.refund(any())).thenReturn(new RefundResult("re_1", false));
    var releaseFailure = new IllegalStateException("release failed");
    doThrow(releaseFailure).when(book).releasePending(any(Pass.class));
    var command = buy(PassType.STAY);

    assertThatThrownBy(() -> service.purchase(command))
        .isInstanceOf(PassNotCreatedException.class)
        .hasCause(failure)
        .satisfies(thrown -> assertThat(thrown.getSuppressed()).containsExactly(releaseFailure));
  }
}
