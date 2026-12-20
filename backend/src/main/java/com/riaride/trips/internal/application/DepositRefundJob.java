package com.riaride.trips.internal.application;

import com.riaride.maintenance.TicketPassLinks;
import com.riaride.passes.PassDeposits;
import com.riaride.payments.OvertimeChargeResult;
import com.riaride.payments.OvertimeCharges;
import com.riaride.payments.TransientPaymentException;
import com.riaride.trips.internal.domain.Trip;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.OptionalLong;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Settles the deposit of each closed pass once every trip of it is settled (RIA-114, BR5;
 * architecture, section 5).
 *
 * <p>A trip is settled once it never started, or ended with no overtime, or with its overtime
 * charged or left unpaid. The unpaid amount is the one the payment recorded, not what today's
 * overtime rules would compute, and it is taken from the deposit (Product Owner, 3 December). It
 * lives in trips, since passes cannot depend on trips. A pass whose trips are not all settled yet,
 * or whose refund failed for now, stays for the next run, so a retry needs no event of its own. A
 * pass with an open maintenance ticket linked to it stays too: its technician may still attribute
 * damage to the guest, which withholds the deposit.
 */
@Component
public class DepositRefundJob {

  private static final Logger log = LoggerFactory.getLogger(DepositRefundJob.class);

  // Well past the last overtime retry (OvertimeRetryJob, about 15 minutes): an overtime still not
  // recorded by then was lost, and the deposit would stay held for good without someone's help.
  private static final Duration OVERTIME_RECORDED_WITHIN = Duration.ofHours(1);

  private final PassDeposits deposits;
  private final TripRepository trips;
  private final TripOvertimeReader overtime;
  private final OvertimeCharges charges;
  private final TicketPassLinks ticketLinks;
  private final Clock clock;

  DepositRefundJob(
      PassDeposits deposits,
      TripRepository trips,
      TripOvertimeReader overtime,
      OvertimeCharges charges,
      TicketPassLinks ticketLinks,
      Clock clock) {
    this.deposits = deposits;
    this.trips = trips;
    this.overtime = overtime;
    this.charges = charges;
    this.ticketLinks = ticketLinks;
    this.clock = clock;
  }

  /**
   * Settles the held deposit of every closed pass whose trips are all settled, keeping back their
   * unpaid overtime.
   *
   * <p>Runs every {@code riaride.trips.deposit-refund-check-interval}. A pass that fails is logged
   * and tried again on the next run; it never stops the others.
   */
  @Scheduled(
      initialDelayString = "${riaride.trips.deposit-refund-check-interval}",
      fixedDelayString = "${riaride.trips.deposit-refund-check-interval}")
  public void settleDeposits() {
    for (var passId : deposits.findClosedPassesWithHeldDeposit()) {
      try {
        // A ticket linked to the pass may still end with damage attributed to the guest.
        if (ticketLinks.hasOpenTicketLinkedTo(passId)) {
          continue;
        }
        var unpaid = unpaidOvertimeOnceSettled(passId);
        if (unpaid.isPresent()) {
          deposits.settleDeposit(passId, unpaid.getAsLong());
        }
      } catch (TransientPaymentException failedForNow) {
        log.warn(
            "Deposit refund of pass {} failed for now ({}); retrying on the next run",
            passId,
            failedForNow.reason());
      } catch (RuntimeException notSettled) {
        // The messages are the application's own, without personal data (QA Manual 3.4).
        log.error(
            "Deposit of pass {} not settled ({}: {}); retrying on the next run",
            passId,
            notSettled.getClass().getSimpleName(),
            notSettled.getMessage());
      }
    }
  }

  // The overtime left unpaid on the pass's trips, or empty while a trip is in progress or its
  // overtime is still being charged.
  private OptionalLong unpaidOvertimeOnceSettled(UUID passId) {
    long unpaid = 0;
    for (var trip : trips.findByPassId(passId)) {
      if (trip.getStatus() == TripStatus.FAILED) {
        continue;
      }
      if (trip.getStatus() != TripStatus.ENDED) {
        return OptionalLong.empty();
      }
      var recorded = charges.recordedOf("trip-" + trip.getId() + ":overtime");
      if (recorded.isPresent()) {
        if (recorded.get().result() == OvertimeChargeResult.FAILED) {
          unpaid += recorded.get().amountCents();
        }
      } else if (!hasNoOvertime(trip)) {
        warnIfLost(passId, trip);
        return OptionalLong.empty();
      }
    }
    return OptionalLong.of(unpaid);
  }

  // What the trip recorded when it ended, not what today's overtime settings would compute (#131
  // review); computed only for a trip that ended before it was recorded.
  private boolean hasNoOvertime(Trip trip) {
    var recorded = trip.recordedOvertimeCents();
    if (recorded.isPresent()) {
      return recorded.getAsLong() == 0;
    }
    return overtime
        .of(trip)
        .map(TripOvertime::outcome)
        .filter(outcome -> outcome.status() == OvertimeStatus.NONE)
        .isPresent();
  }

  private void warnIfLost(UUID passId, Trip trip) {
    if (trip.getEndedAt() != null
        && trip.getEndedAt().plus(OVERTIME_RECORDED_WITHIN).isBefore(clock.instant())) {
      log.warn(
          "Overtime of trip {} still not recorded an hour after it ended; the deposit of pass {}"
              + " stays held until it is",
          trip.getId(),
          passId);
    }
  }
}
