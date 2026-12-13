package com.riaride.passes.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.passes.internal.persistence.PassRepository;
import com.riaride.payments.PaymentGateway;
import com.riaride.payments.PermanentPaymentException;
import com.riaride.payments.PurchaseResult;
import com.riaride.payments.TransientPaymentException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): the job that settles pass purchases left pending (RIA-174). A purchase
// left pending by a backend that stopped between the charge and its record is asked about at the
// payment provider by its reference: a successful payment confirms the pass, none releases the
// reservation, and any doubt leaves it for the next run, so a charge is never left with no pass.
@ExtendWith(MockitoExtension.class)
class StalePurchaseReconciliationJobTest {

  private static final Duration TIMEOUT = Duration.ofMinutes(15);
  private static final UUID PASS = UUID.fromString("0ca7add9-0d29-380f-80b5-f8bed8397bea");
  private static final UUID OTHER_PASS = UUID.fromString("1db8bee0-1e3a-491f-91c6-09cfe94a8cfb");
  private static final PurchaseResult PAID =
      new PurchaseResult("pi_purchase", "cus_guest", "pm_saved_card");

  @Mock private PassRepository passes;

  @Mock private PaymentGateway gateway;

  @Mock private PassBook book;

  private StalePurchaseReconciliationJob job;

  @BeforeEach
  void setUp() {
    job = new StalePurchaseReconciliationJob(passes, gateway, book, TIMEOUT);
  }

  private void pendingLongerThanTheTimeout(UUID... passIds) {
    when(passes.findIdsOfPurchasesPendingLongerThan(TIMEOUT.toSeconds()))
        .thenReturn(List.of(passIds));
  }

  @Requirement("RIA-174")
  @Test
  void shouldConfirmAPurchaseWhosePaymentSucceeded() {
    pendingLongerThanTheTimeout(PASS);
    when(gateway.findSucceededPurchase("pass-" + PASS)).thenReturn(Optional.of(PAID));
    when(book.confirmLeftPending(PASS, PAID)).thenReturn(true);

    var outcome = job.reconcile();

    assertThat(outcome).isEqualTo(new StalePurchaseReconciliationJob.Outcome(1, 0, 0));
    verify(book, never()).releaseLeftPending(any());
  }

  @Requirement("RIA-174")
  @Test
  void shouldReleaseAPurchaseWithNoSuccessfulPayment() {
    pendingLongerThanTheTimeout(PASS);
    when(gateway.findSucceededPurchase("pass-" + PASS)).thenReturn(Optional.empty());
    when(book.releaseLeftPending(PASS)).thenReturn(true);

    var outcome = job.reconcile();

    assertThat(outcome).isEqualTo(new StalePurchaseReconciliationJob.Outcome(0, 1, 0));
    verify(book, never()).confirmLeftPending(any(), any());
  }

  // A payment still processing may yet succeed: releasing the pass now could leave a charge with
  // no pass, so it is asked about again on the next run.
  @Requirement("RIA-174")
  @Test
  void shouldLeaveAPurchaseWhosePaymentIsStillProcessing() {
    pendingLongerThanTheTimeout(PASS);
    when(gateway.findSucceededPurchase("pass-" + PASS))
        .thenThrow(new TransientPaymentException("processing", "Still processing", null));

    var outcome = job.reconcile();

    assertThat(outcome).isEqualTo(new StalePurchaseReconciliationJob.Outcome(0, 0, 1));
    verify(book, never()).confirmLeftPending(any(), any());
    verify(book, never()).releaseLeftPending(any());
  }

  // A provider that refuses the lookup has not said that nothing was charged.
  @Requirement("RIA-174")
  @Test
  void shouldLeaveAPurchaseWhenTheProviderRefusesTheLookup() {
    pendingLongerThanTheTimeout(PASS);
    when(gateway.findSucceededPurchase("pass-" + PASS))
        .thenThrow(new PermanentPaymentException("invalid_request", "Search refused", null));

    var outcome = job.reconcile();

    assertThat(outcome).isEqualTo(new StalePurchaseReconciliationJob.Outcome(0, 0, 1));
    verify(book, never()).releaseLeftPending(any());
  }

  // One pass that fails does not stop the others.
  @Requirement("RIA-174")
  @Test
  void shouldSettleTheOtherPurchasesWhenOneFails() {
    pendingLongerThanTheTimeout(PASS, OTHER_PASS);
    when(gateway.findSucceededPurchase("pass-" + PASS))
        .thenThrow(new TransientPaymentException("api_connection_error", "No answer", null));
    when(gateway.findSucceededPurchase("pass-" + OTHER_PASS)).thenReturn(Optional.empty());
    when(book.releaseLeftPending(OTHER_PASS)).thenReturn(true);

    var outcome = job.reconcile();

    assertThat(outcome).isEqualTo(new StalePurchaseReconciliationJob.Outcome(0, 1, 1));
  }

  // A purchase that finished in the meantime is no longer PENDING: the book changes nothing, and
  // the run does not count it.
  @Requirement("RIA-174")
  @Test
  void shouldNotCountAPurchaseThatFinishedInTheMeantime() {
    pendingLongerThanTheTimeout(PASS);
    when(gateway.findSucceededPurchase("pass-" + PASS)).thenReturn(Optional.of(PAID));
    when(book.confirmLeftPending(PASS, PAID)).thenReturn(false);

    var outcome = job.reconcile();

    assertThat(outcome).isEqualTo(new StalePurchaseReconciliationJob.Outcome(0, 0, 0));
  }

  @Requirement("RIA-174")
  @Test
  void shouldAskNothingWhenNoPurchaseIsPendingForTooLong() {
    pendingLongerThanTheTimeout();

    var outcome = job.reconcile();

    assertThat(outcome).isEqualTo(new StalePurchaseReconciliationJob.Outcome(0, 0, 0));
    verifyNoInteractions(gateway, book);
  }
}
