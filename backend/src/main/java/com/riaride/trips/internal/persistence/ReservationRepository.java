package com.riaride.trips.internal.persistence;

import com.riaride.trips.internal.domain.Reservation;
import com.riaride.trips.internal.domain.ReservationStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stores the reservations; the lookups that decide a hold lock its row. */
public interface ReservationRepository extends JpaRepository<Reservation, UUID> {

  /** Counts the reservations in this status, for the active bookings gauge (RIA-143). */
  long countByStatus(ReservationStatus status);

  /**
   * Finds the pass's reservation in this status, locked (SELECT ... FOR UPDATE).
   *
   * <p>A pass has one active reservation at most (uq_reservation_active_per_pass). Locked, so a
   * start that reuses or ends the hold never races ReservationExpiryJob.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Reservation> findByPassIdAndStatus(UUID passId, ReservationStatus status);

  /**
   * Finds the pass's reservation in this status without a lock, for a read-only answer (RIA-1098).
   */
  @Query("select r from Reservation r where r.passId = :passId and r.status = :status")
  Optional<Reservation> readByPassIdAndStatus(
      @Param("passId") UUID passId, @Param("status") ReservationStatus status);

  /**
   * Returns the ids of the reservations in this status that expire at or before {@code now}.
   *
   * <p>Ids only: ReservationExpiryJob then expires each reservation in a transaction of its own.
   */
  @Query("select r.id from Reservation r where r.status = :status and r.expiresAt <= :now")
  List<UUID> findIdsByStatusAndExpiresAtLessThanEqual(
      @Param("status") ReservationStatus status, @Param("now") Instant now);

  /**
   * Finds the bike's reservation in this status, locked (SELECT ... FOR UPDATE).
   *
   * <p>A bike has at most one active reservation (V7, uq_reservation_active_per_vehicle).
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Reservation> findByVehicleIdAndStatus(UUID vehicleId, ReservationStatus status);

  /** Finds the reservation by id, locked (SELECT ... FOR UPDATE). */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from Reservation r where r.id = :id")
  Optional<Reservation> findByIdForUpdate(@Param("id") UUID id);
}
