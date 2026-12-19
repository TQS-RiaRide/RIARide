package com.riaride.trips.internal.persistence;

import com.riaride.trips.StartedTrip;
import com.riaride.trips.internal.domain.Trip;
import com.riaride.trips.internal.domain.TripStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stores the trips and answers the queries the trips module and its KPIs need. */
public interface TripRepository extends JpaRepository<Trip, UUID> {

  /** Returns whether the pass has a trip in one of these statuses. */
  boolean existsByPassIdAndStatusIn(UUID passId, Collection<TripStatus> statuses);

  /** Counts the trips in one of these statuses, for the active trips gauge (RIA-143). */
  long countByStatusIn(Collection<TripStatus> statuses);

  /** Returns every trip of a pass, to tell whether they are all settled (RIA-114). */
  List<Trip> findByPassId(UUID passId);

  /** Returns whether a trip on this reservation is in this status. */
  boolean existsByReservationIdAndStatus(UUID reservationId, TripStatus status);

  /**
   * Finds the bike's latest trip, which an UNLOCKED reading confirms or answers with LOCK.
   *
   * <p>Locked (SELECT ... FOR UPDATE), so the unlock confirmation and the timeout job never decide
   * the same trip at once. The vehicle code is the id telemetry reports.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Trip> findFirstByVehicleCodeOrderByRequestedAtDesc(String vehicleCode);

  /**
   * Finds the trip on which a guest reported this maintenance ticket (RIA-3830, RIA-114), so a
   * later trip by another guest cannot receive the link.
   */
  Optional<Trip> findByProblemTicketId(UUID problemTicketId);

  /**
   * Finds the latest trip of a bike in one of the given statuses, without locking it (RIA-114):
   * skips {@code FAILED} unlocks and {@code STARTING} trips so they do not hide the guest who
   * actually used the bike.
   */
  Optional<Trip> findFirstByVehicleIdAndStatusInOrderByRequestedAtDesc(
      UUID vehicleId, Collection<TripStatus> statuses);

  /**
   * Finds the latest trip of a bike, without locking it (RIA-114): the guest a new maintenance
   * ticket for the bike may concern.
   */
  Optional<Trip> findFirstByVehicleIdOrderByRequestedAtDesc(UUID vehicleId);

  /**
   * Returns the ids of the trips in this status requested at or before {@code cutoff}.
   *
   * <p>Ids only: the timeout job then fails each trip in a transaction of its own.
   */
  @Query("select t.id from Trip t where t.status = :status and t.requestedAt <= :cutoff")
  List<UUID> findIdsByStatusAndRequestedAtLessThanEqual(
      @Param("status") TripStatus status, @Param("cutoff") Instant cutoff);

  /** Finds the trip by id, locked (SELECT ... FOR UPDATE). */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from Trip t where t.id = :id")
  Optional<Trip> findByIdForUpdate(@Param("id") UUID id);

  /** Finds the trip by id when it is this guest's. */
  Optional<Trip> findByIdAndGuestId(UUID id, UUID guestId);

  /**
   * Returns a guest's trips, newest first, at most 100 (RIA-107).
   *
   * <p>ix_trip_guest_id serves it. The id breaks a tie between trips requested at the same instant,
   * so the order is the same on every call. Capped at 100, as a stay never comes near it (Product
   * Specification, section 5).
   */
  List<Trip> findTop100ByGuestIdOrderByRequestedAtDescIdDesc(UUID guestId);

  /**
   * Finds the guest's trip as a projection, read before the trip is locked (EndTripService,
   * RIA-55).
   */
  @Query(
      "select t.status as status, t.vehicleId as vehicleId from Trip t"
          + " where t.id = :id and t.guestId = :guestId")
  Optional<TripState> findStateByIdAndGuestId(@Param("id") UUID id, @Param("guestId") UUID guestId);

  /**
   * Finds the guest's trip as a projection, read before the bike and trip rows are locked in order
   * (ReportProblemService, RIA-3830).
   */
  @Query(
      "select t.status as status, t.endedAt as endedAt, t.vehicleCode as vehicleCode,"
          + " t.problemTicketId as problemTicketId from Trip t"
          + " where t.id = :id and t.guestId = :guestId")
  Optional<TripProblemTarget> findProblemTargetByIdAndGuestId(
      @Param("id") UUID id, @Param("guestId") UUID guestId);

  /**
   * Returns the started trips that tell where each bike was in [from, to), in the order they
   * started, for the service KPIs (RIA-1130): those that overlap the period, and for each bike the
   * last one that ended before it and the first one that started after it. The other trips change
   * nothing in the period, so the query stays bounded however many trips there are.
   */
  @Query(
      """
      select new com.riaride.trips.StartedTrip(t.vehicleId, t.hubId, t.startedAt, t.endHubId,
          t.endedAt)
      from Trip t
      where t.startedAt is not null
        and ((t.startedAt < :to and (t.endedAt is null or t.endedAt >= :from))
          or t.endedAt = (select max(e.endedAt) from Trip e
              where e.vehicleId = t.vehicleId and e.endedAt < :from)
          or t.startedAt = (select min(s.startedAt) from Trip s
              where s.vehicleId = t.vehicleId and s.startedAt >= :to))
      order by t.startedAt, t.id
      """)
  List<StartedTrip> findStartedTripsAround(@Param("from") Instant from, @Param("to") Instant to);

  /**
   * Returns the trips started in [from, to), per start hub, for the service KPIs (RIA-122, Product
   * Owner decision in RIA-127).
   *
   * <p>Only trips in use or ended count. An ended trip adds its whole trip time, even past {@code
   * to}; a trip still in use counts with no trip time yet.
   */
  @Query(
      value =
          """
          select hub_id as hubId, count(*) as trips,
                 cast(coalesce(sum(extract(epoch from ended_at - started_at)), 0) as bigint)
                     as tripSeconds
          from trip
          where status in ('IN_USE', 'ENDED') and started_at >= :from and started_at < :to
          group by hub_id
          """,
      nativeQuery = true)
  List<StartedTripTotals> totalsOfTripsStartedBetween(
      @Param("from") Instant from, @Param("to") Instant to);
}
