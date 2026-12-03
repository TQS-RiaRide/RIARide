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
import java.time.Instant;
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
// run tries again with the same key.
@ExtendWith(MockitoExtension.class)
class DepositSettlementServiceTest {

  private static final UUID GUEST = UUID.fromString("5b7f0c2e-0d1a-4a7e-9a55-3c2d1e0f4a11");
  private static final Instant STAY_ENDS = Instant.parse("2026-12-03T00:00:00Z");

  @Mock private PassRepository passes;

  @Mock private DepositRefunds refunds;

  private DepositSettlementService service;
  private Pass pass;

  @BeforeEach
  void setUp() {
    service =
        new DepositSettlementService(passes, refunds, TransactionOperations.withoutTransaction());
    pass = Pass.purchase(GUEST, new PassPrice(PassType.STAY, 4000, 5000), GUEST + ":p", STAY_ENDS);
    pass.confirmPayment();
  }

  private String key() {
    return "pass-" + pass.getId() + ":deposit";
  }

  private void givenThePassIsClosed() {
    pass.closeIfEndedAt(STAY_ENDS.plusSeconds(60));
    when(passes.findById(pass.getId())).thenReturn(Optional.of(pass));
    when(passes.findByIdForUpdate(pass.getId())).thenReturn(Optional.of(pass));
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

    assertThat(service.settleDeposit(pass.getId(), Money.cents(0)))
        .isEqualTo(DepositSettlement.REFUNDED);
    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.REFUNDED);
    assertThat(pass.getDepositRefundedCents()).isEqualTo(5000);
  }

  @Requirement("RIA-114")
  @Test
  void shouldTakeTheUnpaidOvertimeFromTheDeposit() {
    givenThePassIsClosed();
    when(refunds.refund(pass.getId(), Money.cents(4600), key()))
        .thenReturn(DepositRefundResult.REFUNDED);

    assertThat(service.settleDeposit(pass.getId(), Money.cents(400)))
        .isEqualTo(DepositSettlement.REFUNDED);
    assertThat(pass.getDepositRefundedCents()).isEqualTo(4600);
  }

  @Requirement("RIA-114")
  @Test
  void shouldWithholdTheDepositWhenTheUnpaidOvertimeTakesItAll() {
    givenThePassIsClosed();

    assertThat(service.settleDeposit(pass.getId(), Money.cents(5000)))
        .isEqualTo(DepositSettlement.WITHHELD);
    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.WITHHELD);
    verifyNoInteractions(refunds);
  }

  @Requirement("RIA-114")
  @Test
  void shouldMarkARefundRefusedForGood() {
    givenThePassIsClosed();
    when(refunds.refund(pass.getId(), Money.cents(5000), key()))
        .thenReturn(DepositRefundResult.FAILED);

    assertThat(service.settleDeposit(pass.getId(), Money.cents(0)))
        .isEqualTo(DepositSettlement.REFUND_FAILED);
    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.REFUND_FAILED);
  }

  @Requirement("RIA-114")
  @Test
  void shouldKeepTheDepositHeldWhenTheProviderFailsForNow() {
    givenThePassIsClosed();
    when(refunds.refund(pass.getId(), Money.cents(5000), key()))
        .thenThrow(new TransientPaymentException("api_error", "Stripe is down", null));

    assertThatThrownBy(() -> service.settleDeposit(pass.getId(), Money.cents(0)))
        .isInstanceOf(TransientPaymentException.class);
    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.HELD);
  }

  @Requirement("RIA-114")
  @Test
  void shouldNotSettleTheDepositOfAPassStillOpen() {
    when(passes.findById(pass.getId())).thenReturn(Optional.of(pass));

    assertThat(service.settleDeposit(pass.getId(), Money.cents(0)))
        .isEqualTo(DepositSettlement.NOT_DUE);
    verifyNoInteractions(refunds);
  }

  // A second run, or a concurrent one, finds the deposit already settled.
  @Requirement("RIA-114")
  @Test
  void shouldNotSettleADepositTwice() {
    givenThePassIsClosed();
    pass.depositRefunded(5000);

    assertThat(service.settleDeposit(pass.getId(), Money.cents(0)))
        .isEqualTo(DepositSettlement.NOT_DUE);
    verify(refunds, never()).refund(any(), any(), anyString());
  }
}
