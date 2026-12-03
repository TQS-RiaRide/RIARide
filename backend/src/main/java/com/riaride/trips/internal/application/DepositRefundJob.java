package com.riaride.trips.internal.application;

import com.riaride.passes.PassDeposits;
import com.riaride.payments.TransientPaymentException;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.TripRepository;
import java.util.OptionalLong;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Settles the deposit of each closed pass once every trip of it is settled (RIA-114, BR5;
// architecture, section 5). A trip is settled once it never started, or ended with its overtime,
// if any, charged or left unpaid; the unpaid overtime is taken from the deposit (Product Owner,
// 3 December). It lives in trips, since passes cannot depend on trips. A pass whose trips are not
// all settled yet, or whose refund failed for now, stays for the next run, so a retry needs no
// event of its own.
@Component
public class DepositRefundJob {

  private static final Logger log = LoggerFactory.getLogger(DepositRefundJob.class);

  private final PassDeposits deposits;
  private final TripRepository trips;
  private final TripOvertimeReader overtime;

  DepositRefundJob(PassDeposits deposits, TripRepository trips, TripOvertimeReader overtime) {
    this.deposits = deposits;
    this.trips = trips;
    this.overtime = overtime;
  }

  @Scheduled(
      initialDelayString = "${riaride.trips.deposit-refund-check-interval}",
      fixedDelayString = "${riaride.trips.deposit-refund-check-interval}")
  public void settleDeposits() {
    for (var passId : deposits.findClosedPassesWithHeldDeposit()) {
      try {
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
        log.error(
            "Deposit of pass {} not settled ({}); retrying on the next run",
            passId,
            notSettled.getClass().getSimpleName());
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
      var outcome = overtime.of(trip).map(TripOvertime::outcome).orElse(null);
      if (outcome == null || outcome.status() == OvertimeStatus.PENDING) {
        return OptionalLong.empty();
      }
      if (outcome.status() == OvertimeStatus.UNPAID) {
        unpaid += outcome.amountCents();
      }
    }
    return OptionalLong.of(unpaid);
  }
}
