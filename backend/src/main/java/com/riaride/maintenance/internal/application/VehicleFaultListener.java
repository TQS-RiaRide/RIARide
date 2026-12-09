package com.riaride.maintenance.internal.application;

import com.riaride.telemetry.VehicleFaultDetected;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// Opens a maintenance ticket for each fault a bike reports over telemetry (RIA-97).
//
// A synchronous @EventListener, not an @ApplicationModuleListener after commit: it runs in the
// telemetry port's transaction, so the ticket is stored before the MQTT message is acknowledged
// (architecture README, section 4, the same exception to the communication rule as
// VehicleTelemetryListener in fleet). FaultTicketService joins that transaction.
@Component
class VehicleFaultListener {

  private final FaultTicketService tickets;

  VehicleFaultListener(FaultTicketService tickets) {
    this.tickets = tickets;
  }

  @EventListener
  void on(VehicleFaultDetected fault) {
    tickets.openForFault(
        fault.vehicleCode(), fault.messageId(), fault.faultCode(), fault.description());
  }
}
