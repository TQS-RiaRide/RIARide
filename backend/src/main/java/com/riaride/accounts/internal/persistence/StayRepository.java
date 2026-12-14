package com.riaride.accounts.internal.persistence;

import com.riaride.accounts.internal.domain.Stay;
import com.riaride.accounts.internal.domain.StayCode;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stores the stays registered at check-in. */
public interface StayRepository extends JpaRepository<Stay, UUID> {

  /** Tells whether a stay already has this code. */
  boolean existsByStayCode(StayCode stayCode);

  /** Finds the stay and locks its row for writing until the transaction ends. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from Stay s where s.id = :id")
  Optional<Stay> findByIdForUpdate(@Param("id") UUID id);

  /** Finds the stay and keeps others from changing it until the transaction ends. */
  @Lock(LockModeType.PESSIMISTIC_READ)
  @Query("select s from Stay s where s.id = :id")
  Optional<Stay> findByIdForShare(@Param("id") UUID id);

  /** Finds the stay with this code. */
  Optional<Stay> findByStayCode(StayCode stayCode);

  /**
   * Finds the stays of a hotel that have not ended (BR1): still active and checking out today or
   * later, newest check-in first.
   *
   * @param hotelId the hotel
   * @param today the current date in Vila Ria
   */
  @Query(
      "select s from Stay s where s.hotelId = :hotelId and s.status = 'ACTIVE'"
          + " and s.checkOut >= :today order by s.checkIn desc, s.guestName")
  List<Stay> findCurrentAtHotel(UUID hotelId, LocalDate today);

  /**
   * Finds the stays of every hotel that have not ended (BR1), newest check-in first.
   *
   * @param today the current date in Vila Ria
   */
  @Query(
      "select s from Stay s where s.status = 'ACTIVE' and s.checkOut >= :today"
          + " order by s.checkIn desc, s.guestName")
  List<Stay> findCurrent(LocalDate today);
}
