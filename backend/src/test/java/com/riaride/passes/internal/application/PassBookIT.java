package com.riaride.passes.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.IntegrationTest;
import com.riaride.TestRows;
import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.domain.PassStatus;
import com.riaride.passes.internal.persistence.PassRepository;
import com.riaride.payments.PurchaseResult;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// Integration test (Failsafe): a purchase retried while the reconciliation job (RIA-174) settles
// the same pending pass, on PostgreSQL in Testcontainers (review of #192). The retry read the
// pass while it was pending; by the time it confirms it, the job has confirmed it with the same
// payment. The retry gets the paid pass back, and the payment is recorded once.
@IntegrationTest
class PassBookIT {

  private static final PurchaseResult PAID =
      new PurchaseResult("pi_left_pending", "cus_guest", "pm_saved_card");

  @Autowired private PassBook book;

  @Autowired private PassRepository passes;

  @Autowired private JdbcTemplate jdbc;

  private UUID passId;

  @BeforeEach
  void pendingPurchase() {
    // Random per test: stay codes and guest emails are unique in the shared database.
    var unique = UUID.randomUUID().toString().substring(0, 7).toUpperCase();
    var guestId = TestRows.guest(jdbc, "B" + unique, "guest-" + unique + "@example.test");
    passId = TestRows.pass(jdbc, guestId, "PENDING");
  }

  @AfterEach
  void removePurchase() {
    jdbc.update("delete from payment where pass_id = ?", passId);
    jdbc.update("delete from pass where id = ?", passId);
  }

  private int payments() {
    return jdbc.queryForObject(
        "select count(*) from payment where pass_id = ?", Integer.class, passId);
  }

  @Requirement("RIA-174")
  @Test
  void shouldReturnThePassTheJobConfirmedAndRecordItsPaymentOnce() {
    var readByTheRetry = passes.findById(passId).orElseThrow();

    assertThat(book.confirmLeftPending(passId, PAID)).isTrue();
    var paidBefore = book.confirm(readByTheRetry, "guest:purchase-key", PAID);

    assertThat(paidBefore).map(Pass::getStatus).contains(PassStatus.INACTIVE);
    assertThat(payments()).isOne();
  }

  @Requirement("RIA-174")
  @Test
  void shouldConfirmAPendingPassAndRecordItsPayment() {
    var pending = passes.findById(passId).orElseThrow();

    var paidBefore = book.confirm(pending, "guest:purchase-key", PAID);

    assertThat(paidBefore).isEmpty();
    assertThat(passes.findById(passId)).map(Pass::getStatus).contains(PassStatus.INACTIVE);
    assertThat(payments()).isOne();
  }
}
