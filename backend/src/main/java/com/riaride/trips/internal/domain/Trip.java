package com.riaride.trips.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.OptionalLong;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * A guest's trip on the bike their pass holds (Reservation).
 *
 * <p>It is STARTING from the request until telemetry confirms the unlock; it becomes IN_USE only if
 * that happens before the unlock timeout, and FAILED otherwise (RIA-54, BR13). The timeout is
 * passed in, so the rule does not depend on configuration. A trip in use is ENDED at a hub with a
 * free slot (RIA-55, BR10).
 */
@Entity
@Table(name = "trip")
public class Trip implements Persistable<UUID> {

  // How far the simulator's clock may be behind the server's, as for battery readings. It is longer
  // than the unlock timeout, so an UNLOCKED reading left from a failed attempt can confirm a retry
  // made within the minute; that is accepted, since the bike is physically unlocked.
  static final Duration MAX_CLOCK_SKEW = Duration.ofMinutes(1);

  @Id private UUID id;

  @Column(name = "guest_id", nullable = false, updatable = false)
  private UUID guestId;

  @Column(name = "pass_id", nullable = false, updatable = false)
  private UUID passId;

  @Column(name = "reservation_id", nullable = false, updatable = false)
  private UUID reservationId;

  @Column(name = "vehicle_id", nullable = false, updatable = false)
  private UUID vehicleId;

  @Column(name = "vehicle_code", nullable = false, updatable = false, length = 32)
  private String vehicleCode;

  // The hub the bike was reserved at, where a failed start locks it again.
  @Column(name = "hub_id", updatable = false)
  private UUID hubId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private TripStatus status;

  @Column(name = "requested_at", nullable = false, updatable = false)
  private Instant requestedAt;

  @Column(name = "started_at")
  private Instant startedAt;

  @Column(name = "failed_at")
  private Instant failedAt;

  @Column(name = "ended_at")
  private Instant endedAt;

  // The hub the bike was docked at when the trip ended.
  @Column(name = "end_hub_id")
  private UUID endHubId;

  // The unlock confirmation and the timeout job may update the same trip at once.
  // The overtime due, fixed when the trip ends (RIA-114), so a later change to the overtime
  // settings
  // changes neither its charge nor the deposit refund. Null for a trip not ended, or ended before
  // it was recorded.
  @Column(name = "overtime_cents")
  private Long overtimeCents;

  // The ticket of the problem the guest reported with this trip's bike (RIA-133), at most one.
  @Column(name = "problem_ticket_id")
  private UUID problemTicketId;

  @Version private long version;

  // The id is assigned in the domain, so JPA cannot tell a new trip from an existing one.
  @Transient private boolean isNew;

  /** Creates an empty trip for JPA. */
  protected Trip() {
    // for JPA
  }

  private Trip(Reservation reservation, UUID guestId, Instant now) {
    this.id = UUID.randomUUID();
    this.guestId = guestId;
    this.passId = reservation.getPassId();
    this.reservationId = reservation.getId();
    this.vehicleId = reservation.getVehicleId();
    this.vehicleCode = reservation.getVehicleCode();
    this.hubId = reservation.getHubId();
    this.status = TripStatus.STARTING;
    this.requestedAt = now;
    this.isNew = true;
  }

  /**
   * Requests a trip on the bike the reservation holds; it is STARTING until the unlock is
   * confirmed.
   *
   * @param reservation the pass's reservation of the bike
   * @param guestId the guest riding
   * @param now when the start was requested
   * @return a new STARTING trip, not yet stored
   * @throws IllegalArgumentException if any argument is null
   */
  public static Trip requestStart(Reservation reservation, UUID guestId, Instant now) {
    if (reservation == null || guestId == null || now == null) {
      throw new IllegalArgumentException("A trip needs a reservation, a guest and a request time");
    }
    return new Trip(reservation, guestId, now);
  }

  /**
   * Returns whether the unlock is overdue at {@code now}.
   *
   * <p>Exactly at the timeout the unlock is already late: "within 30 seconds" means before 30 s.
   *
   * @param now the current time
   * @param timeout how long after the request telemetry has to confirm the unlock (BR13)
   * @return true once {@code timeout} has passed since the request
   */
  public boolean isUnlockOverdue(Instant now, Duration timeout) {
    return !now.isBefore(requestedAt.plus(timeout));
  }

  /**
   * Applies an UNLOCKED reading emitted at {@code emittedAt} and handled at {@code now}.
   *
   * <p>A reading emitted more than MAX_CLOCK_SKEW (one minute) before the request was not caused by
   * this trip's UNLOCK (a redelivered QoS 1 message) and changes nothing. A late unlock fails the
   * trip, so the bike is locked again instead of starting a trip the guest was told had failed. An
   * unlock in time puts the trip IN_USE, started at {@code now}. For an ended trip, a reading
   * emitted more than MAX_CLOCK_SKEW after the end was not sent during the ride: the bike was
   * unlocked with no trip (RIA-1134).
   *
   * @param emittedAt when the bike emitted the reading
   * @param now when the reading is handled
   * @param timeout how long after the request telemetry has to confirm the unlock (BR13)
   * @return what the reading did to this trip
   */
  public UnlockOutcome confirmUnlock(Instant emittedAt, Instant now, Duration timeout) {
    if (emittedAt.isBefore(requestedAt.minus(MAX_CLOCK_SKEW))) {
      return UnlockOutcome.STALE;
    }
    if (status == TripStatus.IN_USE) {
      return UnlockOutcome.ALREADY_STARTED;
    }
    if (status == TripStatus.ENDED) {
      return emittedAt.isAfter(endedAt.plus(MAX_CLOCK_SKEW))
          ? UnlockOutcome.UNLOCKED_AFTER_END
          : UnlockOutcome.ALREADY_ENDED;
    }
    if (status == TripStatus.FAILED) {
      return UnlockOutcome.TOO_LATE;
    }
    if (failIfUnlockOverdue(now, timeout)) {
      return UnlockOutcome.TOO_LATE;
    }
    this.status = TripStatus.IN_USE;
    this.startedAt = now;
    return UnlockOutcome.STARTED;
  }

  /**
   * Fails the trip although the unlock came in time, because the bike or the pass could no longer
   * take it, so the bike is locked again.
   *
   * <p>Called in the transaction that confirmed the unlock; the start time is cleared.
   *
   * @param now when the trip failed
   * @throws IllegalStateException if the trip already failed
   */
  public void failStart(Instant now) {
    if (status == TripStatus.FAILED) {
      throw new IllegalStateException("The trip already failed");
    }
    this.status = TripStatus.FAILED;
    this.startedAt = null;
    this.failedAt = now;
  }

  /**
   * Ends the trip: the guest returned the bike at a hub with a free slot (RIA-55, BR10).
   *
   * <p>The hub's free slot is checked by the fleet module, in the same transaction.
   *
   * @param hubId the hub the bike was docked at
   * @param now when the trip ended
   * @throws IllegalArgumentException if the hub or the time is null
   * @throws IllegalStateException if the trip is not in use
   */
  public void end(UUID hubId, Instant now) {
    if (hubId == null || now == null) {
      throw new IllegalArgumentException("A trip ends at a hub and at a time");
    }
    if (status != TripStatus.IN_USE) {
      throw new IllegalStateException("Only a trip in use can end");
    }
    this.status = TripStatus.ENDED;
    this.endedAt = now;
    this.endHubId = hubId;
  }

  /**
   * Fails the trip if it is still starting and its unlock is overdue (BR13).
   *
   * @param now the current time
   * @param timeout how long after the request telemetry has to confirm the unlock
   * @return true only when this call fails the trip
   */
  public boolean failIfUnlockOverdue(Instant now, Duration timeout) {
    if (status != TripStatus.STARTING || !isUnlockOverdue(now, timeout)) {
      return false;
    }
    this.status = TripStatus.FAILED;
    this.failedAt = now;
    return true;
  }

  /**
   * Records the overtime due, fixed when the trip ends (RIA-114), so a later change to the overtime
   * settings changes neither its charge nor the deposit refund.
   *
   * @param cents the overtime due, in euro cents
   * @throws IllegalArgumentException if {@code cents} is negative
   * @throws IllegalStateException if the trip has not ended or its overtime is already recorded
   */
  public void recordOvertime(long cents) {
    if (cents < 0) {
      throw new IllegalArgumentException("Overtime is never negative");
    }
    if (status != TripStatus.ENDED || overtimeCents != null) {
      throw new IllegalStateException("The overtime is recorded once, when the trip ends");
    }
    this.overtimeCents = cents;
  }

  /**
   * Returns the overtime recorded when the trip ended, in euro cents.
   *
   * @return the overtime, or empty for a trip not ended, or ended before overtime was recorded
   */
  public OptionalLong recordedOvertimeCents() {
    return overtimeCents == null ? OptionalLong.empty() : OptionalLong.of(overtimeCents);
  }

  @Override
  public UUID getId() {
    return id;
  }

  @Override
  public boolean isNew() {
    return isNew;
  }

  @PostLoad
  @PostPersist
  void markNotNew() {
    this.isNew = false;
  }

  public UUID getGuestId() {
    return guestId;
  }

  public UUID getPassId() {
    return passId;
  }

  public UUID getReservationId() {
    return reservationId;
  }

  public UUID getVehicleId() {
    return vehicleId;
  }

  public UUID getProblemTicketId() {
    return problemTicketId;
  }

  /** Whether the guest already reported a problem with this trip's bike (RIA-133). */
  public boolean hasProblemReported() {
    return problemTicketId != null;
  }

  /**
   * Whether the guest may report a problem with this trip's bike: they hold it (IN_USE) or returned
   * it no longer than {@code window} ago (ENDED). Later, someone else may have the bike, and a
   * report would flag their ride. A trip still starting, or one that failed, never gave them the
   * bike.
   *
   * @param now the time of the report
   * @param window how long after the end a report is still accepted
   */
  public boolean canReportProblem(Instant now, Duration window) {
    return isReportable(status, endedAt, now, window);
  }

  /**
   * Whether a trip in this status and end time accepts a guest problem report at {@code now}.
   *
   * @param status the trip's status
   * @param endedAt when the trip ended, required when {@code status} is {@link TripStatus#ENDED}
   * @param now the time of the report
   * @param window how long after the end a report is still accepted
   */
  public static boolean isReportable(
      TripStatus status, Instant endedAt, Instant now, Duration window) {
    return status == TripStatus.IN_USE
        || (status == TripStatus.ENDED && !now.isAfter(endedAt.plus(window)));
  }

  /**
   * Remembers the ticket of the problem the guest reported (RIA-133).
   *
   * @throws IllegalStateException if a problem was already reported with this trip
   */
  public void recordProblem(UUID ticketId) {
    if (problemTicketId != null) {
      throw new IllegalStateException("A problem was already reported with this trip");
    }
    this.problemTicketId = ticketId;
  }

  public String getVehicleCode() {
    return vehicleCode;
  }

  public UUID getHubId() {
    return hubId;
  }

  public TripStatus getStatus() {
    return status;
  }

  public Instant getRequestedAt() {
    return requestedAt;
  }

  public Instant getStartedAt() {
    return startedAt;
  }

  public Instant getFailedAt() {
    return failedAt;
  }

  public Instant getEndedAt() {
    return endedAt;
  }

  public UUID getEndHubId() {
    return endHubId;
  }
}
