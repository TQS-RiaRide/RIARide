package com.riaride.maintenance.internal.application;

import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Marks the open tickets whose SLA deadline has been reached as out of SLA, the exact deadline
 * included (RIA-95), so the operator sees them on the dashboard. Each ticket is marked in a
 * transaction of its own, under its row lock, and checked again there: one closed in time in the
 * meantime, or already marked by a concurrent run, is left alone. It locks only the ticket row;
 * CloseTicketService locks the bike, then the ticket, so the two cannot deadlock. A ticket that
 * cannot be marked now is retried on the next run.
 */
@Component
public class SlaBreachJob {

  private static final Logger log = LoggerFactory.getLogger(SlaBreachJob.class);

  private final MaintenanceTicketRepository tickets;
  private final Clock clock;
  private final TransactionOperations transactions;

  SlaBreachJob(
      MaintenanceTicketRepository tickets, Clock clock, TransactionOperations transactions) {
    this.tickets = tickets;
    this.clock = clock;
    this.transactions = transactions;
  }

  /**
   * Marks every open ticket that is due and not yet marked. The first run also waits one interval:
   * without an initial delay, Spring runs the job as soon as the context starts.
   *
   * @return how many tickets this run marked
   */
  @Scheduled(
      initialDelayString = "${riaride.maintenance.sla-check-interval}",
      fixedDelayString = "${riaride.maintenance.sla-check-interval}")
  public int markOverdue() {
    // timestamptz keeps microseconds: the stored mark is the time the answer shows.
    var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    var marked = 0;
    for (var ticketId : tickets.findIdsOfOpenUnmarkedDueBy(now)) {
      try {
        if (Boolean.TRUE.equals(transactions.execute(status -> mark(ticketId, now)))) {
          marked++;
        }
      } catch (RuntimeException notMarked) {
        log.error(
            "Ticket {} past its SLA deadline not marked ({}); retrying on the next run",
            ticketId,
            notMarked.getClass().getSimpleName());
      }
    }
    return marked;
  }

  private boolean mark(UUID ticketId, Instant now) {
    var found = tickets.findByIdForUpdate(ticketId);
    if (found.isEmpty() || !found.get().markOutOfSla(now)) {
      return false;
    }
    log.warn("Ticket {} is out of SLA", ticketId);
    return true;
  }
}
