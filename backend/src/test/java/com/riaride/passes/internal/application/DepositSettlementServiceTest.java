package com.riaride.passes.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.passes.DepositSettlement;
import com.riaride.passes.internal.domain.DepositStatus;
import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.domain.PassPrice;
import com.riaride.passes.internal.domain.PassType;
import com.riaride.passes.internal.persistence.PassRepository;
import com.riaride.payments.DepositRefundResult;
import com.riaride.payments.DepositRefunds;
import com.riaride.payments.Money;
import com.riaride.payments.TransientPaymentException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionOperations;

// Unit test (Surefire): settling the deposit of a closed pass (RIA-114, BR5). The trips module says
// how much overtime was left unpaid once every trip of the pass is settled; the deposit less that
// amount goes back to the card with the pass's own idempotency key. Nothing is left to refund:
// withheld. Refused for good: marked for manual follow-up. Failed for now: still held, so the next
// run tries again with the same key, for 12 hours after the first request at most. Stripe honours
// an idempotency key for about 24 hours, so a later retry could refund twice (#131 review). Past
// that, the refund is marked for manual follow-up, unless the ledger already has it.
@ExtendWith(MockitoExtension.class)
class DepositSettlementServiceTest {

  private static final UUID GUEST = UUID.fromString("5b7f0c2e-0d1a-4a7e-9a55-3c2d1e0f4a11");
  private static final Instant STAY_ENDS = Instant.parse("2026-12-03T00:00:00Z");
  private static final Instant NOW = STAY_ENDS.plus(Duration.ofHours(1));

  @Mock private PassRepository passes;

  @Mock private DepositRefunds refunds;

  private DepositSettlementService service;
  private Pass pass;

  @BeforeEach
  void setUp() {
    service =
        new DepositSettlementService(
            passes,
            refunds,
            TransactionOperations.withoutTransaction(),
            Clock.fixed(NOW, ZoneOffset.UTC));
    pass = Pass.purchase(GUEST, new PassPrice(PassType.STAY, 4000, 5000), GUEST + ":p", STAY_ENDS);
    pass.confirmPayment();
  }

  private String key() {
    return "pass-" + pass.getId() + ":deposit";
  }

  private void givenThePassIsClosed() {
    givenThePassIsClosedButNotLocked();
    // Read again under its lock when an outcome is recorded.
    when(passes.findByIdForUpdate(pass.getId())).thenReturn(Optional.of(pass));
  }

  // A pass whose deposit is already settled is not read again under its lock.
  private void givenThePassIsClosedButNotLocked() {
    pass.closeIfEndedAt(STAY_ENDS.plusSeconds(60));
    when(passes.findById(pass.getId())).thenReturn(Optional.of(pass));
  }

  @Requirement("RIA-114")
  @Test
  void shouldListTheClosedPassesWhoseDepositIsHeld() {
    var ids = List.of(UUID.randomUUID(), UUID.randomUUID());
    when(passes.findIdsOfClosedPassesWithHeldDeposit()).thenReturn(ids);

    assertThat(service.findClosedPassesWithHeldDeposit()).isEqualTo(ids);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefundTheWholeDepositWhenNothingWasLeftUnpaid() {
    givenThePassIsClosed();
    when(refunds.refund(pass.getId(), Money.cents(5000), key()))
        .thenReturn(DepositRefundResult.REFUNDED);

    assertThat(service.settleDeposit(pass.getId(), 0L)).isEqualTo(DepositSettlement.REFUNDED);
    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.REFUNDED);
    assertThat(pass.getDepositRefundedCents()).isEqualTo(5000);
  }

  @Requirement("RIA-114")
  @Test
  void shouldWithholdTheWholeDepositWhenDamageWasAttributedToTheGuest() {
    givenThePassIsClosed();
    service.recordDamage(pass.getId());

    assertThat(service.settleDeposit(pass.getId(), 0L)).isEqualTo(DepositSettlement.WITHHELD);
    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.WITHHELD);
    verifyNoInteractions(refunds);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseToRecordDamageOnAnUnknownPass() {
    var unknown = UUID.randomUUID();
    when(passes.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.recordDamage(unknown))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseToRecordDamageWhenDepositIsAlreadySettled() {
    pass.closeIfEndedAt(STAY_ENDS.plusSeconds(60));
    pass.depositRefunded(5000);
    when(passes.findByIdForUpdate(pass.getId())).thenReturn(Optional.of(pass));

    assertThatThrownBy(() -> service.recordDamage(pass.getId()))
        .isInstanceOf(com.riaride.passes.internal.domain.DepositAlreadySettledException.class);
    assertThat(pass.isDamageAttributed()).isFalse();
  }

  @Requirement("RIA-114")
  @Test
  void shouldTakeTheUnpaidOvertimeFromTheDeposit() {
    givenThePassIsClosed();
    when(refunds.refund(pass.getId(), Money.cents(4600), key()))
        .thenReturn(DepositRefundResult.REFUNDED);

    assertThat(service.settleDeposit(pass.getId(), 400L)).isEqualTo(DepositSettlement.REFUNDED);
    assertThat(pass.getDepositRefundedCents()).isEqualTo(4600);
  }

  @Requirement("RIA-114")
  @Test
  void shouldWithholdTheDepositWhenTheUnpaidOvertimeTakesItAll() {
    givenThePassIsClosed();

    assertThat(service.settleDeposit(pass.getId(), 5000L)).isEqualTo(DepositSettlement.WITHHELD);
    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.WITHHELD);
    verifyNoInteractions(refunds);
  }

  @Requirement("RIA-114")
  @Test
  void shouldMarkARefundRefusedForGood() {
    givenThePassIsClosed();
    when(refunds.refund(pass.getId(), Money.cents(5000), key()))
        .thenReturn(DepositRefundResult.FAILED);

    assertThat(service.settleDeposit(pass.getId(), 0L)).isEqualTo(DepositSettlement.REFUND_FAILED);
    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.REFUND_FAILED);
  }

  @Requirement("RIA-114")
  @Test
  void shouldKeepTheDepositHeldWhenTheProviderFailsForNow() {
    givenThePassIsClosed();
    when(refunds.refund(pass.getId(), Money.cents(5000), key()))
        .thenThrow(new TransientPaymentException("api_error", "Stripe is down", null));

    assertThatThrownBy(() -> service.settleDeposit(pass.getId(), 0L))
        .isInstanceOf(TransientPaymentException.class);
    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.HELD);
  }

  @Requirement("RIA-114")
  @Test
  void shouldNotSettleTheDepositOfAPassStillOpen() {
    when(passes.findById(pass.getId())).thenReturn(Optional.of(pass));

    assertThat(service.settleDeposit(pass.getId(), 0L)).isEqualTo(DepositSettlement.NOT_DUE);
    verifyNoInteractions(refunds);
  }

  // A second run, or a concurrent one, finds the deposit already settled.
  @Requirement("RIA-114")
  @Test
  void shouldNotSettleADepositTwice() {
    givenThePassIsClosedButNotLocked();
    pass.depositRefunded(5000);

    assertThat(service.settleDeposit(pass.getId(), 0L)).isEqualTo(DepositSettlement.NOT_DUE);
    verify(refunds, never()).refund(any(), any(), anyString());
  }

  @Requirement("RIA-114")
  @Test
  void shouldRecordWhenTheRefundWasFirstRequested() {
    givenThePassIsClosed();
    when(refunds.refund(pass.getId(), Money.cents(5000), key()))
        .thenThrow(new TransientPaymentException("api_error", "Stripe is down", null));

    assertThatThrownBy(() -> service.settleDeposit(pass.getId(), 0L))
        .isInstanceOf(TransientPaymentException.class);
    assertThat(pass.getDepositRefundRequestedAt()).isEqualTo(NOW);
  }

  // Boundary: exactly 12 hours after the first request, the refund is still tried.
  @Requirement("RIA-114")
  @Test
  void shouldStillTryTheRefund12HoursAfterTheFirstRequest() {
    givenThePassIsClosed();
    var firstRequest = NOW.minus(Duration.ofHours(12));
    pass.depositRefundRequested(firstRequest);
    when(refunds.refund(pass.getId(), Money.cents(5000), key()))
        .thenReturn(DepositRefundResult.REFUNDED);

    assertThat(service.settleDeposit(pass.getId(), 0L)).isEqualTo(DepositSettlement.REFUNDED);
    assertThat(pass.getDepositRefundRequestedAt()).isEqualTo(firstRequest);
  }

  @Requirement("RIA-114")
  @Test
  void shouldStopTryingAndMarkTheRefundForFollowUpMoreThan12HoursAfterTheFirstRequest() {
    givenThePassIsClosed();
    pass.depositRefundRequested(NOW.minus(Duration.ofHours(12)).minusSeconds(1));

    assertThat(service.settleDeposit(pass.getId(), 0L)).isEqualTo(DepositSettlement.REFUND_FAILED);
    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.REFUND_FAILED);
    verify(refunds, never()).refund(any(), any(), anyString());
  }

  // The refund was made and recorded, but the pass was not updated: the ledger answers.
  @Requirement("RIA-114")
  @Test
  void shouldSettleARefundTheLedgerRecordedEvenAfter12Hours() {
    givenThePassIsClosed();
    pass.depositRefundRequested(NOW.minus(Duration.ofDays(2)));
    when(refunds.recordedResultOf(key())).thenReturn(Optional.of(DepositRefundResult.REFUNDED));

    assertThat(service.settleDeposit(pass.getId(), 0L)).isEqualTo(DepositSettlement.REFUNDED);
    assertThat(pass.getDepositRefundedCents()).isEqualTo(5000);
    verify(refunds, never()).refund(any(), any(), anyString());
  }

  // Read without a lock, the deposit was still held; under the pass's lock, a concurrent run has
  // already refunded it. The refund is not requested again.
  @Requirement("RIA-114")
  @Test
  void shouldNotRequestARefundAConcurrentRunAlreadySettled() {
    pass.closeIfEndedAt(STAY_ENDS.plusSeconds(60));
    var settledMeanwhile =
        Pass.purchase(GUEST, new PassPrice(PassType.STAY, 4000, 5000), GUEST + ":p", STAY_ENDS);
    settledMeanwhile.confirmPayment();
    settledMeanwhile.closeIfEndedAt(STAY_ENDS.plusSeconds(60));
    settledMeanwhile.depositRefunded(5000);
    when(passes.findById(pass.getId())).thenReturn(Optional.of(pass));
    when(passes.findByIdForUpdate(pass.getId())).thenReturn(Optional.of(settledMeanwhile));

    assertThat(service.settleDeposit(pass.getId(), 0L)).isEqualTo(DepositSettlement.NOT_DUE);
    verifyNoInteractions(refunds);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseAPassThatDoesNotExist() {
    var unknown = UUID.randomUUID();
    when(passes.findById(unknown)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.settleDeposit(unknown, 0))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("No pass");
    verifyNoInteractions(refunds);
  }

  // The same race for a deposit that nothing is left to refund: read without a lock it was held,
  // under the lock a concurrent run has already settled it, so it is not withheld again.
  @Requirement("RIA-114")
  @Test
  void shouldNotWithholdADepositAConcurrentRunAlreadySettled() {
    pass.closeIfEndedAt(STAY_ENDS.plusSeconds(60));
    var settledMeanwhile =
        Pass.purchase(GUEST, new PassPrice(PassType.STAY, 4000, 5000), GUEST + ":p", STAY_ENDS);
    settledMeanwhile.confirmPayment();
    settledMeanwhile.closeIfEndedAt(STAY_ENDS.plusSeconds(60));
    settledMeanwhile.depositRefunded(5000);
    when(passes.findById(pass.getId())).thenReturn(Optional.of(pass));
    when(passes.findByIdForUpdate(pass.getId())).thenReturn(Optional.of(settledMeanwhile));

    // The unpaid overtime takes the whole deposit, so there is nothing to refund.
    assertThat(service.settleDeposit(pass.getId(), 5000L)).isEqualTo(DepositSettlement.NOT_DUE);
    assertThat(settledMeanwhile.getDepositStatus()).isEqualTo(DepositStatus.REFUNDED);
    verifyNoInteractions(refunds);
  }
}
