package com.riaride.trips.internal.application;

import com.riaride.maintenance.GuestProblemReports;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A guest reports a problem with the bike of one of their trips (RIA-133).
 *
 * <p>The bike is the trip's, never one the guest names, so a guest cannot take another bike out of
 * service. The ticket is opened by the maintenance module in the same transaction that remembers it
 * on the trip, and a trip reports one problem at most. After the trip ends the guest has 30
 * minutes: later, someone else may have the bike.
 */
@Service
public class ReportProblemService {

  /** How long after a trip ends the guest may still report a problem with its bike. */
  static final Duration REPORT_WINDOW = Duration.ofMinutes(30);

  private final TripQueryService trips;
  private final TripRepository repository;
  private final GuestProblemReports reports;
  private final Clock clock;

  /** Creates the service with its collaborators. */
  public ReportProblemService(
      TripQueryService trips, TripRepository repository, GuestProblemReports reports, Clock clock) {
    this.trips = trips;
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
    return trips
        .findForGuest(keycloakId, tripId)
        .map(trip -> {
          if (!trip.canReportProblem(clock.instant(), REPORT_WINDOW)) {
            throw new ProblemNotReportableException();
          }
          if (trip.hasProblemReported()) {
            throw new ProblemAlreadyReportedException();
          }
          var ticketId = reports.reportByGuest(trip.getVehicleCode(), description);
          trip.recordProblem(ticketId);
          repository.save(trip);
          return ticketId;
        });
  }
}
