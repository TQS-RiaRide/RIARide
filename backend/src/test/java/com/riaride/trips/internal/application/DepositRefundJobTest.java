package com.riaride.trips.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.maintenance.TicketPassLinks;
import com.riaride.passes.DepositSettlement;
import com.riaride.passes.PassDeposits;
import com.riaride.payments.OvertimeChargeResult;
import com.riaride.payments.OvertimeCharges;
import com.riaride.payments.RecordedOvertime;
import com.riaride.payments.TransientPaymentException;
import com.riaride.trips.internal.domain.Trip;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

// Unit test (Surefire): when the deposit of a closed pass is settled (RIA-114, BR5). Every trip of
// the pass must be settled first: ended with no overtime, or with its overtime charged or left
// unpaid. A trip still in progress, or whose overtime is still being charged, keeps the deposit
// held until a later run. The overtime left unpaid is taken from the deposit (Product Owner,
// 3 December), as the payment records it, not as today's overtime rules would compute it (AI review
// of #131). A trip that never started has nothing to settle. A trip whose overtime is still not
// recorded an hour after it ended is logged, so a deposit held for good does not go unseen.
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class DepositRefundJobTest {

  private static final UUID PASS = UUID.fromString("0ca7add9-0d29-380f-80b5-f8bed8397bea");
  private static final UUID OTHER_PASS = UUID.fromString("1ca7add9-0d29-380f-80b5-f8bed8397bea");
  private static final Instant OVERTIME_FROM = Instant.parse("2026-11-30T13:00:00Z");
  private static final Instant NOW = Instant.parse("2026-12-03T00:05:00Z");

  @Mock private PassDeposits deposits;

  @Mock private TripRepository trips;

  @Mock private TripOvertimeReader overtime;

  @Mock private OvertimeCharges charges;

  @Mock private TicketPassLinks ticketLinks;

  private DepositRefundJob job;

  @BeforeEach
  void setUp() {
    job =
        new DepositRefundJob(
            deposits, trips, overtime, charges, ticketLinks, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  // Only an ended trip is looked up by its id, for the payment of its overtime.
  private static Trip trip(TripStatus status) {
    var trip = mock(Trip.class);
    when(trip.getStatus()).thenReturn(status);
    if (status == TripStatus.ENDED) {
      when(trip.getId()).thenReturn(UUID.randomUUID());
    }
    return trip;
  }

  private static String key(Trip trip) {
    return "trip-" + trip.getId() + ":overtime";
  }

  // The payment the charge recorded (CHARGED, or FAILED for the amount left unpaid), or none: the
  // trip had no overtime, or its charge is still being made.
  private Trip endedWith(OvertimeStatus status, long amountCents) {
    var trip = trip(TripStatus.ENDED);
    switch (status) {
      case CHARGED ->
          when(charges.recordedOf(key(trip)))
              .thenReturn(
                  Optional.of(new RecordedOvertime(OvertimeChargeResult.CHARGED, amountCents)));
      case UNPAID ->
          when(charges.recordedOf(key(trip)))
              .thenReturn(
                  Optional.of(new RecordedOvertime(OvertimeChargeResult.FAILED, amountCents)));
      case NONE, PENDING -> {
        when(charges.recordedOf(key(trip))).thenReturn(Optional.empty());
        if (status == OvertimeStatus.PENDING) {
          // Checked only while the charge is still being made: ended ten minutes ago.
          when(trip.getEndedAt()).thenReturn(NOW.minusSeconds(600));
        }
        when(overtime.of(trip))
            .thenReturn(
                Optional.of(
                    new TripOvertime(
                        OVERTIME_FROM,
                        new OvertimeOutcome(amountCents / 200, amountCents, status))));
      }
    }
    return trip;
  }

  private void givenOnePassWithTrips(Trip... ofThePass) {
    when(deposits.findClosedPassesWithHeldDeposit()).thenReturn(List.of(PASS));
    when(trips.findByPassId(PASS)).thenReturn(List.of(ofThePass));
  }

  // A ticket linked to the pass may still end with damage attributed to the guest, so the deposit
  // is not settled while one is open (architecture, section 5).
  @Requirement("RIA-114")
  @Test
  void shouldKeepTheDepositHeldWhileATicketLinkedToThePassIsOpen() {
    when(deposits.findClosedPassesWithHeldDeposit()).thenReturn(List.of(PASS));
    when(ticketLinks.hasOpenTicketLinkedTo(PASS)).thenReturn(true);

    job.settleDeposits();

    verify(deposits, never()).settleDeposit(any(), anyLong());
    verifyNoInteractions(trips);
  }

  @Requirement("RIA-114")
  @Test
  void shouldSettleTheOtherPassesWhileOneWaitsForItsTicket() {
    when(deposits.findClosedPassesWithHeldDeposit()).thenReturn(List.of(PASS, OTHER_PASS));
    when(ticketLinks.hasOpenTicketLinkedTo(PASS)).thenReturn(true);
    when(trips.findByPassId(OTHER_PASS)).thenReturn(List.of());

    job.settleDeposits();

    verify(deposits).settleDeposit(OTHER_PASS, 0L);
    verify(deposits, never()).settleDeposit(PASS, 0L);
  }

  @Requirement("RIA-114")
  @Test
  void shouldSettleTheWholeDepositWhenNoOvertimeWasLeftUnpaid() {
    givenOnePassWithTrips(
        endedWith(OvertimeStatus.NONE, 0), endedWith(OvertimeStatus.CHARGED, 400));

    job.settleDeposits();

    verify(deposits).settleDeposit(PASS, 0L);
  }

  @Requirement("RIA-114")
  @Test
  void shouldTakeTheOvertimeLeftUnpaidFromTheDeposit() {
    givenOnePassWithTrips(
        endedWith(OvertimeStatus.UNPAID, 400), endedWith(OvertimeStatus.UNPAID, 600));

    job.settleDeposits();

    verify(deposits).settleDeposit(PASS, 1000L);
  }

  // The overtime rules may have changed since the charge: the payment's amount is what was unpaid.
  @Requirement("RIA-114")
  @Test
  void shouldTakeTheUnpaidAmountFromThePaymentNotFromTodaysRules() {
    givenOnePassWithTrips(endedWith(OvertimeStatus.UNPAID, 400));

    job.settleDeposits();

    verify(deposits).settleDeposit(PASS, 400L);
    verifyNoInteractions(overtime);
  }

  @Requirement("RIA-114")
  @Test
  void shouldSettleThePassOfATripThatNeverStarted() {
    givenOnePassWithTrips(trip(TripStatus.FAILED));

    job.settleDeposits();

    verify(deposits).settleDeposit(PASS, 0L);
  }

  // A paid pass never used has no trip at all.
  @Requirement("RIA-114")
  @Test
  void shouldSettleAPassWithNoTrip() {
    givenOnePassWithTrips();

    job.settleDeposits();

    verify(deposits).settleDeposit(PASS, 0L);
  }

  @Requirement("RIA-114")
  @Test
  void shouldWaitWhileAnOvertimeChargeIsStillBeingMade(CapturedOutput output) {
    givenOnePassWithTrips(
        endedWith(OvertimeStatus.NONE, 0), endedWith(OvertimeStatus.PENDING, 400));

    job.settleDeposits();

    verify(deposits, never()).settleDeposit(any(), anyLong());
    assertThat(output.getAll()).doesNotContain(PASS.toString());
  }

  @Requirement("RIA-114")
  @Test
  void shouldLogATripWhoseOvertimeIsStillNotRecordedAnHourAfterItEnded(CapturedOutput output) {
    var stuck = endedWith(OvertimeStatus.PENDING, 400);
    when(stuck.getEndedAt()).thenReturn(NOW.minus(Duration.ofMinutes(61)));
    givenOnePassWithTrips(stuck);

    job.settleDeposits();

    verify(deposits, never()).settleDeposit(any(), anyLong());
    assertThat(output.getAll()).contains("WARN").contains(PASS.toString());
  }

  @Requirement("RIA-114")
  @Test
  void shouldWaitWhileATripIsStillInUse(CapturedOutput output) {
    givenOnePassWithTrips(trip(TripStatus.IN_USE));

    job.settleDeposits();

    verify(deposits, never()).settleDeposit(any(), anyLong());
    // Waiting is not a failure: nothing is logged as an error.
    assertThat(output.getAll()).doesNotContain("not settled");
  }

  // A payment provider down for one pass does not stop the others; the next run tries again.
  @Requirement("RIA-114")
  @Test
  void shouldGoOnWithTheOtherPassesWhenOneFailsForNow() {
    when(deposits.findClosedPassesWithHeldDeposit()).thenReturn(List.of(PASS, OTHER_PASS));
    when(trips.findByPassId(PASS)).thenReturn(List.of());
    when(trips.findByPassId(OTHER_PASS)).thenReturn(List.of());
    when(deposits.settleDeposit(PASS, 0L))
        .thenThrow(new TransientPaymentException("api_error", "Stripe is down", null));
    when(deposits.settleDeposit(OTHER_PASS, 0L)).thenReturn(DepositSettlement.REFUNDED);

    job.settleDeposits();

    verify(deposits).settleDeposit(OTHER_PASS, 0L);
  }

  // A transient failure leaves the pass held for the next run, which retries and settles it.
  @Requirement("RIA-114")
  @Test
  void shouldRetryTransientRefundFailureOnNextRunAndSucceed(CapturedOutput output) {
    givenOnePassWithTrips();
    when(deposits.settleDeposit(PASS, 0L))
        .thenThrow(new TransientPaymentException("api_error", "Stripe is down", null))
        .thenReturn(DepositSettlement.REFUNDED);

    job.settleDeposits();
    job.settleDeposits();

    verify(deposits, times(2)).settleDeposit(PASS, 0L);
    assertThat(output.getAll())
        .contains("WARN")
        .contains("failed for now (api_error)")
        .contains(PASS.toString());
  }

  // The log says why, so an error that will not go away can be followed up.
  @Requirement("RIA-114")
  @Test
  void shouldLogWhyADepositWasNotSettled(CapturedOutput output) {
    givenOnePassWithTrips();
    when(deposits.settleDeposit(PASS, 0L))
        .thenThrow(new IllegalStateException("The pass has no purchase payment"));

    job.settleDeposits();

    assertThat(output.getAll()).contains("The pass has no purchase payment");
  }

  // #131 review: whether a trip had overtime is what it recorded when it ended, not what today's
  // settings would compute.
  @Requirement("RIA-114")
  @Test
  void shouldRefundWhenTheTripRecordedNoOvertimeWhenItEnded() {
    var trip = trip(TripStatus.ENDED);
    when(trip.recordedOvertimeCents()).thenReturn(OptionalLong.of(0));
    when(charges.recordedOf(key(trip))).thenReturn(Optional.empty());
    givenOnePassWithTrips(trip);

    job.settleDeposits();

    verify(deposits).settleDeposit(PASS, 0L);
    verifyNoInteractions(overtime);
  }

  @Requirement("RIA-114")
  @Test
  void shouldWaitForTheChargeOfAnOvertimeTheTripRecordedWhenItEnded() {
    var trip = trip(TripStatus.ENDED);
    when(trip.recordedOvertimeCents()).thenReturn(OptionalLong.of(400));
    when(charges.recordedOf(key(trip))).thenReturn(Optional.empty());
    givenOnePassWithTrips(trip);

    job.settleDeposits();

    verify(deposits, never()).settleDeposit(any(), anyLong());
    verifyNoInteractions(overtime);
  }
}
