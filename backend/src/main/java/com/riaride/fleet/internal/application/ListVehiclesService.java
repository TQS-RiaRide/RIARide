package com.riaride.fleet.internal.application;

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
    return vehicles.findAll(Sort.by("code")).stream()
        .map(vehicle -> ListedVehicle.of(vehicle, vehicle.isBookable(policy)))
        .toList();
  }
}
