package com.riaride.trips.internal.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.passes.DepositSettlement;
import com.riaride.passes.PassDeposits;
import com.riaride.payments.Money;
import com.riaride.payments.TransientPaymentException;
import com.riaride.trips.internal.domain.Trip;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): when the deposit of a closed pass is settled (RIA-114, BR5). Every trip of
// the pass must be settled first: ended with no overtime, or with its overtime charged or left
// unpaid. A trip still in progress, or whose overtime is still being charged, keeps the deposit
// held until a later run. The overtime left unpaid is taken from the deposit (Product Owner,
// 3 December). A trip that never started has nothing to settle.
@ExtendWith(MockitoExtension.class)
class DepositRefundJobTest {

  private static final UUID PASS = UUID.fromString("0ca7add9-0d29-380f-80b5-f8bed8397bea");
  private static final UUID OTHER_PASS = UUID.fromString("1ca7add9-0d29-380f-80b5-f8bed8397bea");
  private static final Instant OVERTIME_FROM = Instant.parse("2026-11-30T13:00:00Z");

  @Mock private PassDeposits deposits;

  @Mock private TripRepository trips;

  @Mock private TripOvertimeReader overtime;

  private DepositRefundJob job;

  @BeforeEach
  void setUp() {
    job = new DepositRefundJob(deposits, trips, overtime);
  }

  private Trip trip(TripStatus status) {
    var trip = org.mockito.Mockito.mock(Trip.class);
    org.mockito.Mockito.lenient().when(trip.getStatus()).thenReturn(status);
    return trip;
  }

  private Trip endedWith(OvertimeStatus status, long amountCents) {
    var trip = trip(TripStatus.ENDED);
    var blocks = amountCents == 0 ? 0 : (int) (amountCents / 200);
    when(overtime.of(trip))
        .thenReturn(
            Optional.of(
                new TripOvertime(OVERTIME_FROM, new OvertimeOutcome(blocks, amountCents, status))));
    return trip;
  }

  private void givenOnePassWithTrips(Trip... ofThePass) {
    when(deposits.findClosedPassesWithHeldDeposit()).thenReturn(List.of(PASS));
    when(trips.findByPassId(PASS)).thenReturn(List.of(ofThePass));
  }

  @Requirement("RIA-114")
  @Test
  void shouldSettleTheWholeDepositWhenEveryTripEndedWithoutOvertime() {
    givenOnePassWithTrips(
        endedWith(OvertimeStatus.NONE, 0), endedWith(OvertimeStatus.CHARGED, 400));

    job.settleDeposits();

    verify(deposits).settleDeposit(PASS, Money.cents(0));
  }

  @Requirement("RIA-114")
  @Test
  void shouldTakeTheOvertimeLeftUnpaidFromTheDeposit() {
    givenOnePassWithTrips(
        endedWith(OvertimeStatus.UNPAID, 400), endedWith(OvertimeStatus.UNPAID, 600));

    job.settleDeposits();

    verify(deposits).settleDeposit(PASS, Money.cents(1000));
  }

  @Requirement("RIA-114")
  @Test
  void shouldSettleThePassOfATripThatNeverStarted() {
    givenOnePassWithTrips(trip(TripStatus.FAILED));

    job.settleDeposits();

    verify(deposits).settleDeposit(PASS, Money.cents(0));
  }

  // A paid pass never used has no trip at all.
  @Requirement("RIA-114")
  @Test
  void shouldSettleAPassWithNoTrip() {
    givenOnePassWithTrips();

    job.settleDeposits();

    verify(deposits).settleDeposit(PASS, Money.cents(0));
  }

  @Requirement("RIA-114")
  @Test
  void shouldWaitWhileAnOvertimeChargeIsStillBeingMade() {
    givenOnePassWithTrips(
        endedWith(OvertimeStatus.NONE, 0), endedWith(OvertimeStatus.PENDING, 400));

    job.settleDeposits();

    verify(deposits, never()).settleDeposit(any(), any());
  }

  @Requirement("RIA-114")
  @Test
  void shouldWaitWhileATripIsStillInUse() {
    givenOnePassWithTrips(trip(TripStatus.IN_USE));

    job.settleDeposits();

    verify(deposits, never()).settleDeposit(any(), any());
  }

  // A payment provider down for one pass does not stop the others; the next run tries again.
  @Requirement("RIA-114")
  @Test
  void shouldGoOnWithTheOtherPassesWhenOneFailsForNow() {
    when(deposits.findClosedPassesWithHeldDeposit()).thenReturn(List.of(PASS, OTHER_PASS));
    when(trips.findByPassId(PASS)).thenReturn(List.of());
    when(trips.findByPassId(OTHER_PASS)).thenReturn(List.of());
    when(deposits.settleDeposit(PASS, Money.cents(0)))
        .thenThrow(new TransientPaymentException("api_error", "Stripe is down", null));
    when(deposits.settleDeposit(OTHER_PASS, Money.cents(0))).thenReturn(DepositSettlement.REFUNDED);

    job.settleDeposits();

    verify(deposits).settleDeposit(OTHER_PASS, Money.cents(0));
  }
}
