package com.riaride.passes.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// Unit test (Surefire): the deposit at the end of a pass (RIA-114, BR5). It is settled once the
// pass is closed: refunded, less any overtime left unpaid (Product Owner, 3 December); withheld
// when the unpaid overtime takes all of it; or marked for manual follow-up when the refund is
// refused. A deposit is settled once only.
class PassDepositTest {

  private static final UUID GUEST = UUID.fromString("5b7f0c2e-0d1a-4a7e-9a55-3c2d1e0f4a11");
  private static final Instant STAY_ENDS = Instant.parse("2026-12-03T00:00:00Z");
  private static final Instant AFTER = STAY_ENDS.plusSeconds(300);

  private static Pass paidPass() {
    var pass =
        Pass.purchase(GUEST, new PassPrice(PassType.STAY, 4000, 5000), GUEST + ":p", STAY_ENDS);
    pass.confirmPayment();
    return pass;
  }

  private static Pass closedPass() {
    var pass = paidPass();
    pass.closeIfEndedAt(AFTER);
    return pass;
  }

  // Boundaries: nothing unpaid, part of the deposit, all of it, more than it.
  @Requirement("RIA-114")
  @ParameterizedTest(name = "unpaid {0} cents leaves {1} cents to refund")
  @CsvSource({"0, 5000", "400, 4600", "4999, 1", "5000, 0", "6200, 0"})
  void shouldRefundTheDepositLessTheUnpaidOvertime(long unpaid, long refund) {
    assertThat(closedPass().depositRefundAfter(unpaid)).isEqualTo(refund);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseANegativeUnpaidAmount() {
    var pass = closedPass();

    assertThatThrownBy(() -> pass.depositRefundAfter(-1))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Requirement("RIA-114")
  @ParameterizedTest(name = "damage attributed with {0} cents unpaid leaves nothing to refund")
  @CsvSource({"0", "400", "5000"})
  void shouldRefundNothingWhenDamageWasAttributedToTheGuest(long unpaid) {
    var pass = closedPass();

    pass.damageAttributed();

    assertThat(pass.depositRefundAfter(unpaid)).isZero();
  }

  @Requirement("RIA-114")
  @Test
  void shouldRecordDamageBeforeThePassIsClosed() {
    var pass = paidPass();

    pass.damageAttributed();
    pass.closeIfEndedAt(AFTER);

    assertThat(pass.depositRefundAfter(0)).isZero();
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseDamageAttributedAfterTheDepositWasSettled() {
    var pass = closedPass();
    pass.depositRefunded(5000);

    assertThatThrownBy(pass::damageAttributed).isInstanceOf(DepositAlreadySettledException.class);
    assertThat(pass.isDamageAttributed()).isFalse();
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseDamageAttributedAfterRefundWasRequested() {
    var pass = closedPass();
    pass.depositRefundRequested(AFTER);

    assertThatThrownBy(pass::damageAttributed).isInstanceOf(DepositAlreadySettledException.class);
    assertThat(pass.isDamageAttributed()).isFalse();
  }

  @Requirement("RIA-114")
  @Test
  void shouldAwaitTheSettlementOfItsDepositOnlyOnceClosed() {
    assertThat(paidPass().awaitsDepositSettlement()).isFalse();
    assertThat(closedPass().awaitsDepositSettlement()).isTrue();
  }

  @Requirement("RIA-114")
  @Test
  void shouldRecordTheRefundedAmount() {
    var pass = closedPass();

    pass.depositRefunded(4600);

    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.REFUNDED);
    assertThat(pass.getDepositRefundedCents()).isEqualTo(4600);
    assertThat(pass.awaitsDepositSettlement()).isFalse();
  }

  @Requirement("RIA-114")
  @Test
  void shouldWithholdADepositTheUnpaidOvertimeTakesInFull() {
    var pass = closedPass();

    pass.depositWithheld();

    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.WITHHELD);
    assertThat(pass.getDepositRefundedCents()).isZero();
  }

  @Requirement("RIA-114")
  @Test
  void shouldMarkARefundRefusedForManualFollowUp() {
    var pass = closedPass();

    pass.depositRefundFailed();

    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.REFUND_FAILED);
    assertThat(pass.awaitsDepositSettlement()).isFalse();
  }

  @Requirement("RIA-114")
  @Test
  void shouldNotSettleTheDepositOfAPassStillOpen() {
    var pass = paidPass();

    assertThatThrownBy(() -> pass.depositRefunded(5000)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(pass::depositWithheld).isInstanceOf(IllegalStateException.class);
  }

  @Requirement("RIA-114")
  @Test
  void shouldSettleADepositOnceOnly() {
    var pass = closedPass();
    pass.depositRefunded(5000);

    assertThatThrownBy(() -> pass.depositRefunded(5000)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(pass::depositRefundFailed).isInstanceOf(IllegalStateException.class);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseARefundAboveTheDeposit() {
    var pass = closedPass();

    assertThatThrownBy(() -> pass.depositRefunded(5001))
        .isInstanceOf(IllegalArgumentException.class);
  }

  // Stripe honours an idempotency key for about 24 hours (#131 review): the first request is kept,
  // so the retries can stop before a new refund could be made with the same key.
  @Requirement("RIA-114")
  @Test
  void shouldKeepTheTimeTheRefundWasFirstRequested() {
    var pass = closedPass();

    pass.depositRefundRequested(AFTER);
    pass.depositRefundRequested(AFTER.plusSeconds(60));

    assertThat(pass.getDepositRefundRequestedAt()).isEqualTo(AFTER);
  }

  @Requirement("RIA-114")
  @Test
  void shouldNotRequestTheRefundOfAPassStillOpen() {
    var pass = paidPass();

    assertThatThrownBy(() -> pass.depositRefundRequested(AFTER))
        .isInstanceOf(IllegalStateException.class);
  }

  // The boundary of a valid refund: a deposit kept in full is refunded as 0 cents, which is not a
  // negative amount.
  @Requirement("RIA-114")
  @Test
  void shouldRecordARefundOfNothingWhenTheUnpaidOvertimeTakesTheWholeDeposit() {
    var pass = closedPass();

    pass.depositRefunded(0);

    assertThat(pass.getDepositStatus()).isEqualTo(DepositStatus.REFUNDED);
    assertThat(pass.getDepositRefundedCents()).isZero();
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseANegativeRefund() {
    var pass = closedPass();

    assertThatThrownBy(() -> pass.depositRefunded(-1)).isInstanceOf(IllegalArgumentException.class);
  }
}
