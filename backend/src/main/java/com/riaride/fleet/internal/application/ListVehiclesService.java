package com.riaride.fleet.internal.application;

import com.riaride.fleet.VehicleType;
import com.riaride.fleet.internal.domain.BookingBatteryPolicy;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lists every registered vehicle, also the ones at no hub (in use or retired), for the fleet
 * dashboard (RIA-1139).
 */
@Service
public class ListVehiclesService {

  private final VehicleRepository vehicles;
  private final BookingBatteryPolicy policy;

  /** Creates the service with the vehicle repository and the booking battery policy. */
  public ListVehiclesService(VehicleRepository vehicles, BookingBatteryPolicy policy) {
    this.vehicles = vehicles;
    this.policy = policy;
  }

  /** Returns every vehicle, ordered by code. */
  @Transactional(readOnly = true)
  public List<ListedVehicle> list() {
    return list(null);
  }

  /**
   * Returns every vehicle of the given type, ordered by code (RIA-3823).
   *
   * @param type the vehicle type to filter by, or null for every type
   */
  @Transactional(readOnly = true)
  public List<ListedVehicle> list(VehicleType type) {
    return vehicles.findAll(Sort.by("code")).stream()
        .filter(vehicle -> type == null || vehicle.getType() == type)
        .map(vehicle -> ListedVehicle.of(vehicle, vehicle.isBookable(policy)))
        .toList();
  }
}
