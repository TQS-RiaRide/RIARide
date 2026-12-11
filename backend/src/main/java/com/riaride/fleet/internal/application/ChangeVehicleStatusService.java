package com.riaride.fleet.internal.application;

import com.riaride.fleet.VehicleNotFoundException;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets an operator activate, deactivate or retire a bike (RIA-91).
 *
 * <p>The rules are in {@link Vehicle#changeStatusAsOperator}.
 */
@Service
public class ChangeVehicleStatusService {

  private final VehicleRepository vehicles;

  /** Creates the service with the vehicle repository. */
  public ChangeVehicleStatusService(VehicleRepository vehicles) {
    this.vehicles = vehicles;
  }

  /**
   * Changes the bike's status as the operator asked.
   *
   * <p>The vehicle row is locked until the transaction ends, so a guest cannot reserve the bike
   * between the status check and the change: one waits for the other and then sees its result.
   *
   * @return the changed vehicle
   * @throws VehicleNotFoundException when no bike has this id
   * @throws com.riaride.fleet.internal.domain.InvalidVehicleException when the target is not
   *     AVAILABLE, MAINTENANCE or RETIRED
   * @throws com.riaride.fleet.internal.domain.VehicleStatusChangeRefusedException when the bike
   *     cannot reach the target from its current status
   */
  @Transactional
  public Vehicle change(UUID vehicleId, VehicleStatus target) {
    var vehicle =
        vehicles.findByIdForUpdate(vehicleId).orElseThrow(VehicleNotFoundException::withId);
    vehicle.changeStatusAsOperator(target);
    return vehicle;
  }
}
