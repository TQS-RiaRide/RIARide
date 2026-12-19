package com.riaride.passes.internal.persistence;

import com.riaride.passes.internal.domain.HotelVehicleTypeRule;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Persistence repository for per-hotel allowed vehicle type rules (RIA-3823, BR14). */
public interface HotelVehicleTypeRuleRepository extends JpaRepository<HotelVehicleTypeRule, UUID> {

  /** Locks the hotel's rule row for update so concurrent edits serialize cleanly. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from HotelVehicleTypeRule r where r.hotelId = :hotelId")
  Optional<HotelVehicleTypeRule> findByIdForUpdate(@Param("hotelId") UUID hotelId);
}
