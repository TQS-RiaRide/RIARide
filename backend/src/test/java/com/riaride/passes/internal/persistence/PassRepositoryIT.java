package com.riaride.passes.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.RowLocks;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.domain.PassPrice;
import com.riaride.passes.internal.domain.PassStatus;
import com.riaride.passes.internal.domain.PassType;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// Integration test (Failsafe): the pass and pass_price tables, their
// constraints,
// the end of the stay and the activation and expiry times of the first trip (RIA-87), and the pass
// row lock on PostgreSQL in Testcontainers.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class PassRepositoryIT {

  // Random per run: the lock test commits its rows, so a failed cleanup must not block later runs.
  private static final String STAY_CODE =
      "P" + UUID.randomUUID().toString().substring(0, 7).toUpperCase();
  private static final String LOCK_PASS = "select id from pass where id = ? for update nowait";
  private static final Instant FIRST_TRIP = Instant.parse("2026-11-30T10:00:10Z");
  private static final Instant STAY_ENDS = Instant.parse("2026-12-03T00:00:00Z");

  @Autowired private PassRepository passes;

  @Autowired private PassPriceRepository prices;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private DataSource dataSource;

  @Autowired private PlatformTransactionManager transactionManager;

  @Autowired private TestEntityManager entityManager;

  private UUID guestId;

  @BeforeEach
  void guest() {
    guestId = TestRows.guest(jdbc, STAY_CODE, "rita.almeida@example.test");
  }

  private Instant column(UUID passId, String name) {
    var value =
        jdbc.queryForObject("select " + name + " from pass where id = ?", Timestamp.class, passId);
    return value == null ? null : value.toInstant();
  }

  // BR3: one base price per pass type for the whole group, seeded by V4. Other tests change the
  // amounts on the shared database, so only their presence and sign are checked here.
  @Requirement("RIA-52")
  @Test
  void shouldHoldABasePriceForEveryPassType() {
    var all = prices.findAll();

    assertThat(all)
        .extracting(PassPrice::getPassType)
        .containsExactlyInAnyOrder(PassType.ONE_DAY, PassType.THREE_DAY, PassType.STAY);
    assertThat(all)
        .allSatisfy(price -> {
          assertThat(price.getPriceCents()).isPositive();
          assertThat(price.getDepositCents()).isPositive();
        });
  }

  @Requirement("RIA-52")
  @Test
  void shouldFindTheOpenPassOfAGuestAndIgnoreTheClosedOnes() {
    TestRows.pass(jdbc, guestId, "CLOSED");
    var open = TestRows.pass(jdbc, guestId, "INACTIVE");

    assertThat(passes.findFirstByGuestIdAndStatusIn(guestId, PassStatus.OPEN))
        .get()
        .extracting(Pass::getId)
        .isEqualTo(open);
    assertThat(passes.existsByGuestIdAndStatusIn(guestId, PassStatus.OPEN)).isTrue();
  }

  @Requirement("RIA-52")
  @Test
  void shouldFindNoOpenPassWhenTheGuestHasOnlyClosedOnes() {
    TestRows.pass(jdbc, guestId, "CLOSED");

    assertThat(passes.findFirstByGuestIdAndStatusIn(guestId, PassStatus.OPEN)).isEmpty();
    assertThat(passes.existsByGuestIdAndStatusIn(guestId, PassStatus.OPEN)).isFalse();
  }

  // A pending pass whose payment was refused is removed, but never one that was paid meanwhile.
  @Requirement("RIA-52")
  @Test
  void shouldDeleteAPassOnlyWhileItHasTheGivenStatus() {
    var pending = TestRows.pass(jdbc, guestId, "PENDING");

    assertThat(passes.deleteByIdAndStatus(pending, PassStatus.INACTIVE)).isZero();
    assertThat(passes.existsById(pending)).isTrue();

    assertThat(passes.deleteByIdAndStatus(pending, PassStatus.PENDING)).isOne();
    assertThat(passes.existsById(pending)).isFalse();
  }

  // RIA-174: a purchase left pending for longer than the timeout is settled by
  // StalePurchaseReconciliationJob; a newer pending one, or a paid pass, is left alone. The age is
  // measured with the database's time, which created_at is stored with.
  @Requirement("RIA-174")
  @Test
  void shouldFindThePurchasesPendingLongerThanTheTimeout() {
    var stale = TestRows.pass(jdbc, guestId, "PENDING");
    var recent = TestRows.pass(jdbc, anotherGuest(), "PENDING");
    var paid = TestRows.pass(jdbc, anotherGuest(), "INACTIVE");
    reservedMinutesAgo(stale, 20);
    reservedMinutesAgo(recent, 5);
    reservedMinutesAgo(paid, 20);

    var found = passes.findIdsOfPurchasesPendingLongerThan(Duration.ofMinutes(15).toSeconds());

    assertThat(found).contains(stale).doesNotContain(recent, paid);
  }

  // One open pass per guest, so each pending pass above needs a guest of its own.
  private UUID anotherGuest() {
    var code = "Q" + UUID.randomUUID().toString().substring(0, 7).toUpperCase();
    return TestRows.guest(jdbc, code, code.toLowerCase() + "@example.test");
  }

  private void reservedMinutesAgo(UUID passId, int minutes) {
    jdbc.update(
        "update pass set created_at = now() - make_interval(mins => ?) where id = ?",
        minutes,
        passId);
  }

  // One open pass per guest (RIA-52): the partial unique index refuses a second one, pending
  // included, so a concurrent purchase fails before its card is charged.
  @Requirement("RIA-52")
  @Test
  void shouldRejectASecondOpenPassForTheSameGuest() {
    TestRows.pass(jdbc, guestId, "PENDING");

    assertThatThrownBy(() -> TestRows.pass(jdbc, guestId, "INACTIVE"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldAllowANewPassOnceThePreviousOneIsClosed() {
    TestRows.pass(jdbc, guestId, "CLOSED");
    var price = prices.findById(PassType.ONE_DAY).orElseThrow();

    var saved = passes.saveAndFlush(Pass.purchase(guestId, price, "purchase-key-1", STAY_ENDS));

    assertThat(passes.findById(saved.getId()))
        .get()
        .satisfies(pass -> {
          assertThat(pass.getStatus()).isEqualTo(PassStatus.PENDING);
          assertThat(pass.getPassType()).isEqualTo(PassType.ONE_DAY);
          assertThat(pass.amountToCharge().cents())
              .isEqualTo((long) price.getPriceCents() + price.getDepositCents());
        });
  }

  @Requirement("RIA-87")
  @Test
  void shouldStoreTheEndOfTheStayAndTheExpiryOfTheFirstTrip() {
    var pass =
        Pass.purchase(
            guestId, new PassPrice(PassType.ONE_DAY, 1000, 5000), guestId + ":p1", STAY_ENDS);
    pass.confirmPayment();
    passes.saveAndFlush(pass);
    assertThat(column(pass.getId(), "stay_ends_at")).isEqualTo(STAY_ENDS);
    assertThat(column(pass.getId(), "expires_at")).isNull();

    var stored = passes.findById(pass.getId()).orElseThrow();
    stored.activate(FIRST_TRIP);
    passes.saveAndFlush(stored);
    entityManager.clear();

    assertThat(column(pass.getId(), "activated_at")).isEqualTo(FIRST_TRIP);
    assertThat(column(pass.getId(), "expires_at")).isEqualTo(FIRST_TRIP.plus(Duration.ofHours(24)));
    var reloaded = passes.findById(pass.getId()).orElseThrow();
    assertThat(reloaded.getStayEndsAt()).isEqualTo(STAY_ENDS);
    assertThat(reloaded.getExpiresAt()).isEqualTo(FIRST_TRIP.plus(Duration.ofHours(24)));
  }

  @Requirement("RIA-52")
  @Test
  void shouldRejectAPassStatusTheDomainDoesNotKnowInTheDatabase() {
    var pass = TestRows.pass(jdbc, guestId, "INACTIVE");

    assertThatThrownBy(() -> jdbc.update("update pass set status = 'EXPIRED' where id = ?", pass))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  // A trip start checks the pass inside its own transaction (PassUsageService.canStartTrip), so
  // the pass cannot change between that check and the trip being saved.
  @Requirement("RIA-54")
  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void shouldLockThePassUntilTheTransactionEnds() {
    // Not rolled back: the guest from @BeforeEach is committed here and removed below.
    var passId = TestRows.pass(jdbc, guestId, "INACTIVE");
    try {
      var lockedInside =
          new TransactionTemplate(transactionManager)
              .execute(status -> {
                assertThat(passes.findByIdForUpdate(passId)).isPresent();
                return RowLocks.isLocked(dataSource, LOCK_PASS, passId);
              });

      assertThat(lockedInside).isTrue();
      assertThat(RowLocks.isLocked(dataSource, LOCK_PASS, passId)).isFalse();
    } finally {
      jdbc.update("delete from pass where guest_id = ?", guestId);
      jdbc.update("delete from guest where id = ?", guestId);
      jdbc.update("delete from stay where stay_code = ?", STAY_CODE);
    }
  }
}
