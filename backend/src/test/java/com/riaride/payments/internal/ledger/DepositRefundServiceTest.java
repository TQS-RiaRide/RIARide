package com.riaride.payments.internal.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.payments.DepositRefundResult;
import com.riaride.payments.Money;
import com.riaride.payments.PaymentGateway;
import com.riaride.payments.PermanentPaymentException;
import com.riaride.payments.RefundRequest;
import com.riaride.payments.RefundResult;
import com.riaride.payments.TransientPaymentException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

// Unit test (Surefire): refunding a pass's deposit to the card it was bought with (RIA-114, BR5).
// The refund goes against the purchase payment, once per idempotency key: a key already recorded
// is answered from the ledger, a refusal for good is recorded as FAILED, and a failure for now
// records nothing, so the caller tries again with the same key. Only the same key recorded first by
// another attempt is taken as recorded: any other constraint violation is not hidden (#131 review).
@ExtendWith(MockitoExtension.class)
class DepositRefundServiceTest {

  private static final UUID PASS = UUID.fromString("0ca7add9-0d29-380f-80b5-f8bed8397bea");
  private static final String KEY = "pass-" + PASS + ":deposit";

  @Mock private PaymentRepository payments;

  @Mock private PaymentGateway gateway;

  private DepositRefundService service;

  @BeforeEach
  void setUp() {
    service = new DepositRefundService(payments, gateway);
  }

  private void givenThePurchase() {
    when(payments.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
    when(payments.findFirstByPassIdAndKind(PASS, Payment.Kind.PURCHASE))
        .thenReturn(
            Optional.of(
                Payment.purchase(PASS, 9000, "pi_purchase", "purchase-1", "cus_guest", "pm_card")));
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefundAgainstThePurchaseAndRecordIt() {
    givenThePurchase();
    when(gateway.refund(any(RefundRequest.class))).thenReturn(new RefundResult("re_1", false));

    var result = service.refund(PASS, Money.cents(4600), KEY);

    assertThat(result).isEqualTo(DepositRefundResult.REFUNDED);
    var request = ArgumentCaptor.forClass(RefundRequest.class);
    verify(gateway).refund(request.capture());
    assertThat(request.getValue())
        .isEqualTo(new RefundRequest("pi_purchase", Money.cents(4600), KEY));
    var recorded = ArgumentCaptor.forClass(Payment.class);
    verify(payments).save(recorded.capture());
    assertThat(recorded.getValue().getKind()).isEqualTo(Payment.Kind.DEPOSIT_REFUND);
    assertThat(recorded.getValue().getStatus()).isEqualTo(Payment.Status.SUCCEEDED);
    assertThat(recorded.getValue().getAmountCents()).isEqualTo(4600);
  }

  // Stripe completes a pending refund on its own: it must not be made again.
  @Requirement("RIA-114")
  @Test
  void shouldTreatAPendingRefundAsMade() {
    givenThePurchase();
    when(gateway.refund(any(RefundRequest.class))).thenReturn(new RefundResult("re_1", true));

    assertThat(service.refund(PASS, Money.cents(5000), KEY))
        .isEqualTo(DepositRefundResult.REFUNDED);
  }

  @Requirement("RIA-114")
  @Test
  void shouldAnswerARefundAlreadyRecordedWithoutAskingTheProvider() {
    when(payments.findByIdempotencyKey(KEY))
        .thenReturn(Optional.of(Payment.depositRefund(PASS, 5000, "re_1", KEY)));

    assertThat(service.refund(PASS, Money.cents(5000), KEY))
        .isEqualTo(DepositRefundResult.REFUNDED);
    verifyNoInteractions(gateway);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRecordARefundRefusedForGood() {
    givenThePurchase();
    when(gateway.refund(any(RefundRequest.class)))
        .thenThrow(new PermanentPaymentException("refund_failed", "Stripe refund failed", "re_1"));

    assertThat(service.refund(PASS, Money.cents(5000), KEY)).isEqualTo(DepositRefundResult.FAILED);
    var recorded = ArgumentCaptor.forClass(Payment.class);
    verify(payments).save(recorded.capture());
    assertThat(recorded.getValue().getStatus()).isEqualTo(Payment.Status.FAILED);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRecordNothingWhenTheProviderFailsForNow() {
    givenThePurchase();
    when(gateway.refund(any(RefundRequest.class)))
        .thenThrow(new TransientPaymentException("api_error", "Stripe is down", null));

    assertThatThrownBy(() -> service.refund(PASS, Money.cents(5000), KEY))
        .isInstanceOf(TransientPaymentException.class);
    verify(payments, never()).save(any(Payment.class));
  }

  // Another run recorded the same refund between the lookup and the save: same key, same result.
  @Requirement("RIA-114")
  @Test
  void shouldTakeTheRefundRecordedFirstByAnotherAttempt() {
    when(payments.findByIdempotencyKey(KEY))
        .thenReturn(Optional.empty(), Optional.of(Payment.depositRefund(PASS, 5000, "re_1", KEY)));
    when(payments.findFirstByPassIdAndKind(PASS, Payment.Kind.PURCHASE))
        .thenReturn(
            Optional.of(
                Payment.purchase(PASS, 9000, "pi_purchase", "purchase-1", "cus_guest", "pm_card")));
    when(gateway.refund(any(RefundRequest.class))).thenReturn(new RefundResult("re_1", false));
    when(payments.save(any(Payment.class)))
        .thenThrow(new DataIntegrityViolationException("uq_payment_idempotency_key"));

    assertThat(service.refund(PASS, Money.cents(5000), KEY))
        .isEqualTo(DepositRefundResult.REFUNDED);
  }

  // A violation that is not the same key recorded first (a check or a foreign key) means the refund
  // was made and not recorded: it is thrown, never taken as recorded.
  @Requirement("RIA-114")
  @Test
  void shouldNotHideAViolationWhenNoRefundWasRecordedWithTheKey() {
    givenThePurchase();
    when(gateway.refund(any(RefundRequest.class))).thenReturn(new RefundResult("re_1", false));
    when(payments.save(any(Payment.class)))
        .thenThrow(new DataIntegrityViolationException("ck_payment_kind"));

    assertThatThrownBy(() -> service.refund(PASS, Money.cents(5000), KEY))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Requirement("RIA-114")
  @Test
  void shouldTellTheResultOfARefundAlreadyRecorded() {
    when(payments.findByIdempotencyKey(KEY))
        .thenReturn(Optional.of(Payment.failedDepositRefund(PASS, 5000, KEY)));

    assertThat(service.recordedResultOf(KEY)).contains(DepositRefundResult.FAILED);
    verifyNoInteractions(gateway);
  }

  @Requirement("RIA-114")
  @Test
  void shouldTellThatNoRefundWasRecordedYet() {
    when(payments.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());

    assertThat(service.recordedResultOf(KEY)).isEmpty();
  }
}
