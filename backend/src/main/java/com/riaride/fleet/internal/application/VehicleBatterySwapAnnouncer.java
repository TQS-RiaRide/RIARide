package com.riaride.fleet.internal.application;

import com.riaride.telemetry.VehicleCommands;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

// Tells the simulator that a bike's battery was swapped to 100 % (RIA-3822), once the database
// transaction commits, so a rolled-back swap never sends an MQTT command.
//
// Fire-and-forget (ADR 0006, like UNLOCK and LOCK): if the broker is unreachable or times out at
// commit time, the command is logged and dropped by MqttVehicleCommandPublisher. The simulator's
// next telemetry reading after the swap timestamp may then overwrite the 100 % charge with the old
// level, leaving the bike blocked under BR12 until the simulator charges or another swap runs.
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
