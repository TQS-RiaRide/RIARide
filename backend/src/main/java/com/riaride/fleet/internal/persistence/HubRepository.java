package com.riaride.fleet.internal.persistence;

import com.riaride.fleet.HotelHub;
import com.riaride.fleet.internal.domain.Hub;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stores and finds hubs. */
public interface HubRepository extends JpaRepository<Hub, UUID> {

  /**
   * Tells whether a hub has this name, by exact match: names that differ only in letter case are
   * different hubs.
   */
  boolean existsByName(String name);

  /**
   * Finds the hub and locks its row until the transaction ends (SELECT ... FOR UPDATE), so two
   * requests that dock a bike at the same hub check its free slots one after the other (BR10).
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select h from Hub h where h.id = :id")
  Optional<Hub> findByIdForUpdate(@Param("id") UUID id);

  /** Returns the hubs of the hotels, for the service KPIs (RIA-122); tourist spots are left out. */
  @Query(
      "select new com.riaride.fleet.HotelHub(h.id, h.hotelId) from Hub h"
          + " where h.hotelId is not null")
  List<HotelHub> findHotelHubs();
}
