package com.riaride.fleet.internal.application;

import com.riaride.telemetry.VehicleCommands;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

// Sends a docked bike locked at another hub back to the hub the platform has it at (RIA-1135),
// after the reading that showed it commits. The simulator's LOCK with a hub docks the bike there,
// so its next reading names that hub and it is offered again.
@Component
class MisplacedVehicleSender {

  private static final Logger log = LoggerFactory.getLogger(MisplacedVehicleSender.class);

  private final VehicleCommands commands;

  MisplacedVehicleSender(VehicleCommands commands) {
    this.commands = commands;
  }

  // An operator moved the bike to this hub (RIA-133): once the move commits, the bike is sent LOCK
  // there, as for a misplaced one, and its next reading names the new hub.
  @TransactionalEventListener
  void on(VehicleRelocated relocated) {
    on(new MisplacedVehicle(relocated.vehicleCode(), relocated.hubId()));
  }

  // The reading is already stored: a command that fails must not stop the telemetry thread. The
  // bike's next reading sends it again.
  @TransactionalEventListener
  void on(MisplacedVehicle misplaced) {
    try {
      commands.lock(misplaced.vehicleCode(), misplaced.hubId().toString());
    } catch (RuntimeException failed) {
      log.warn(
          "LOCK for vehicle {} could not be sent: {}",
          misplaced.vehicleCode(),
          failed.getClass().getSimpleName());
    }
  }
}
