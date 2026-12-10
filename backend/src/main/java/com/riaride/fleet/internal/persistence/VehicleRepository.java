package com.riaride.fleet.internal.persistence;

import com.riaride.fleet.HotelBike;
import com.riaride.fleet.internal.domain.Vehicle;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stores and finds vehicles. */
public interface VehicleRepository extends JpaRepository<Vehicle, UUID> {

  /**
   * Finds the vehicle with this code, by exact match. The code is the id the simulator uses in its
   * MQTT topics.
   */
  Optional<Vehicle> findByCode(String code);

  /** Returns the vehicles docked at the hub, ordered by code. */
  List<Vehicle> findByHubIdOrderByCode(UUID hubId);

  /** Returns the bikes docked at these hubs (RIA-116). */
  List<Vehicle> findByHubIdIn(Collection<UUID> hubIds);

  /**
   * Tells whether a vehicle has this code in any letter case.
   *
   * <p>Codes are unique regardless of case, so EB-401 and eb-401 cannot both exist (V6). Written
   * with lower() to match the V6 index; the derived query would use upper() and scan the table.
   */
  @Query("select count(v) > 0 from Vehicle v where lower(v.code) = lower(:code)")
  boolean existsByCodeIgnoreCase(@Param("code") String code);

  /** Counts the vehicles docked at a hub, which take its slots (BR10); a ridden one has no hub. */
  long countByHubId(UUID hubId);

  /**
   * Counts the docked vehicles of every hub that has any, so a full hub can suggest hubs with a
   * free slot in one query (RIA-55).
   *
   * <p>A hub with no vehicle is not listed: all its slots are free.
   */
  @Query(
      "select v.hubId as hubId, count(v) as docked from Vehicle v where v.hubId is not null"
          + " group by v.hubId")
  List<HubOccupancy> countDockedByHub();

  /**
   * Finds the vehicle with this code, in any letter case, and locks its row until the transaction
   * ends (SELECT ... FOR UPDATE).
   *
   * <p>Two trips that ask for the same bike reserve it one after the other, and only the first gets
   * it (RIA-54). The code is compared as V6 indexes it, so the guest may type it in any case.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select v from Vehicle v where lower(v.code) = lower(:code)")
  Optional<Vehicle> findByCodeForUpdate(@Param("code") String code);

  /** Finds the vehicle and locks its row until the transaction ends (SELECT ... FOR UPDATE). */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select v from Vehicle v where v.id = :id")
  Optional<Vehicle> findByIdForUpdate(@Param("id") UUID id);

  /**
   * Returns the bikes of the hotels' fleets, for the service KPIs (RIA-122): docked at a hotel's
   * hub, and neither retired nor deactivated by an operator.
   */
  @Query(
      """
      select new com.riaride.fleet.HotelBike(v.id, h.hotelId, v.createdAt)
      from Vehicle v join Hub h on h.id = v.hubId
      where h.hotelId is not null
        and v.status <> com.riaride.fleet.internal.domain.VehicleStatus.RETIRED
        and v.deactivatedByOperator = false
      """)
  List<HotelBike> findBikesAtHotelHubs();
}
