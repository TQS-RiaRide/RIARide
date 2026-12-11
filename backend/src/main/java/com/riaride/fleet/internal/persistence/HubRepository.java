package com.riaride.fleet.internal.persistence;

import com.riaride.fleet.HotelHub;
import com.riaride.fleet.internal.domain.Hub;
import jakarta.persistence.LockModeType;
import java.util.Collection;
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

  /**
   * Finds the hubs and locks their rows in share mode (SELECT ... FOR SHARE) until the transaction
   * ends, so none is removed while a route through them is saved (RIA-1149).
   */
  @Lock(LockModeType.PESSIMISTIC_READ)
  @Query("select h from Hub h where h.id in :ids")
  List<Hub> findAllForShareByIdIn(@Param("ids") Collection<UUID> ids);

  /**
   * Returns the hubs of the hotels, for the service KPIs (RIA-122); tourist spots are left out.
   * Removed hubs are included, so the trips that started there still count (RIA-1149).
   */
  default List<HotelHub> findHotelHubs() {
    return findHotelHubRows().stream()
        .map(row -> new HotelHub(row.getHubId(), row.getHotelId()))
        .toList();
  }

  /** The rows behind {@link #findHotelHubs}; native, so removed hubs are not filtered out. */
  @Query(
      value = "select id as hubId, hotel_id as hotelId from hub where hotel_id is not null",
      nativeQuery = true)
  List<HotelHubRow> findHotelHubRows();

  /** A row of {@link #findHotelHubRows}. */
  interface HotelHubRow {
    UUID getHubId();

    UUID getHotelId();
  }
}
