package com.riaride.trips.internal.persistence;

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

public interface TripRepository extends JpaRepository<Trip, UUID> {

  boolean existsByPassIdAndStatusIn(UUID passId, Collection<TripStatus> statuses);

  // Every trip of a pass, to tell whether they are all settled (RIA-114).
  List<Trip> findByPassId(UUID passId);

  boolean existsByReservationIdAndStatus(UUID reservationId, TripStatus status);

  // The bike's latest trip, which an UNLOCKED reading confirms or answers with LOCK. Locked
  // (SELECT ... FOR UPDATE), so the unlock confirmation and the timeout job never decide the same
  // trip at once. The vehicle code is the id telemetry reports.
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Trip> findFirstByVehicleCodeOrderByRequestedAtDesc(String vehicleCode);

  // Ids only: the timeout job then fails each trip in a transaction of its own.
  @Query("select t.id from Trip t where t.status = :status and t.requestedAt <= :cutoff")
  List<UUID> findIdsByStatusAndRequestedAtLessThanEqual(
      @Param("status") TripStatus status, @Param("cutoff") Instant cutoff);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from Trip t where t.id = :id")
  Optional<Trip> findByIdForUpdate(@Param("id") UUID id);

  Optional<Trip> findByIdAndGuestId(UUID id, UUID guestId);

  // A guest's trips, newest first (RIA-107); ix_trip_guest_id serves it. The id breaks a tie
  // between trips requested at the same instant, so the order is the same on every call. Capped
  // at 100, as a stay never comes near it (Product Specification, section 5).
  List<Trip> findTop100ByGuestIdOrderByRequestedAtDescIdDesc(UUID guestId);

  // The guest's trip as a projection, read before the trip is locked (EndTripService, RIA-55).
  @Query(
      "select t.status as status, t.vehicleId as vehicleId from Trip t"
          + " where t.id = :id and t.guestId = :guestId")
  Optional<TripState> findStateByIdAndGuestId(@Param("id") UUID id, @Param("guestId") UUID guestId);

  // The trips started in [from, to), per start hub, for the service KPIs (RIA-122, Product Owner
  // decision in RIA-127). An ended trip adds its whole trip time, even past to; a trip still in
  // use counts with no trip time yet.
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
