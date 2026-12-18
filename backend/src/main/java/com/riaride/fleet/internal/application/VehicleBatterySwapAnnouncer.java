package com.riaride.fleet.internal.application;

import com.riaride.telemetry.VehicleCommands;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

// Tells the simulator that a bike's battery was swapped to 100 % (RIA-3822), once the database
// transaction commits, so a rolled-back swap never sends an MQTT command.
@Component
class VehicleBatterySwapAnnouncer {

  private final VehicleCommands commands;

  VehicleBatterySwapAnnouncer(VehicleCommands commands) {
    this.commands = commands;
  }

  @TransactionalEventListener
  void on(VehicleBatterySwapped event) {
    commands.swapBattery(event.vehicleCode());
  }
}
