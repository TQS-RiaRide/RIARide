package com.riaride.trips.internal.application;

import com.riaride.accounts.GuestDirectory;
import com.riaride.maintenance.GuestProblemReports;
import com.riaride.trips.internal.domain.Trip;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A guest reports a problem with the bike of one of their trips (RIA-3830).
 *
 * <p>The bike is the trip's, never one the guest names, so a guest cannot take another bike out of
 * service. The ticket is opened by the maintenance module in the same transaction that remembers it
 * on the trip, and a trip reports one problem at most. After the trip ends the guest has 30
 * minutes: later, someone else may have the bike.
 *
 * <p>The trip is first read as a projection so it is not loaded into the persistence context before
 * locking. Locks are taken in the same order as {@link EndTripService} and telemetry: the vehicle
 * row (fleet, via {@link GuestProblemReports#reportByGuest}) first, then the trip row ({@link
 * TripRepository#findByIdForUpdate}), so concurrent reports never deadlock and the loser rolls back
 * with {@link ProblemAlreadyReportedException} (409) instead of failing on optimistic locking.
 */
@Service
public class ReportProblemService {

  /** How long after a trip ends the guest may still report a problem with its bike. */
  static final Duration REPORT_WINDOW = Duration.ofMinutes(30);

  private final GuestDirectory guests;
  private final TripRepository repository;
  private final GuestProblemReports reports;
  private final Clock clock;

  /** Creates the service with its collaborators. */
  public ReportProblemService(
      GuestDirectory guests, TripRepository repository, GuestProblemReports reports, Clock clock) {
    this.guests = guests;
    this.repository = repository;
    this.reports = reports;
    this.clock = clock;
  }

  /**
   * Opens a ticket for the bike of the guest's trip.
   *
   * @param keycloakId the guest's Keycloak user id
   * @param tripId the trip whose bike has the problem
   * @param description what is wrong
   * @return the new ticket's id, or empty when the trip does not exist or is not the guest's
   * @throws ProblemNotReportableException if the trip never gave the guest the bike
   * @throws ProblemAlreadyReportedException if the guest already reported a problem with this trip
   */
  @Transactional
  public Optional<UUID> report(String keycloakId, UUID tripId, String description) {
    var target =
        guests
            .findGuestId(keycloakId)
            .flatMap(guestId -> repository.findProblemTargetByIdAndGuestId(tripId, guestId));
    if (target.isEmpty()) {
      return Optional.empty();
    }
    var snapshot = target.get();
    if (!Trip.isReportable(
        snapshot.getStatus(), snapshot.getEndedAt(), clock.instant(), REPORT_WINDOW)) {
      throw new ProblemNotReportableException();
    }
    if (snapshot.getProblemTicketId() != null) {
      throw new ProblemAlreadyReportedException();
    }
    var ticketId = reports.reportByGuest(snapshot.getVehicleCode(), description);
    var locked =
        repository.findByIdForUpdate(tripId).orElseThrow(ProblemNotReportableException::new);
    if (locked.hasProblemReported()) {
      throw new ProblemAlreadyReportedException();
    }
    locked.recordProblem(ticketId);
    return Optional.of(ticketId);
  }
}
