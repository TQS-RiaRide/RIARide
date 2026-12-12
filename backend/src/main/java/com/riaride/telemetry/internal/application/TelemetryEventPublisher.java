package com.riaride.telemetry.internal.application;

import com.riaride.telemetry.VehicleFaultDetected;
import com.riaride.telemetry.VehicleTelemetryReceived;
import com.riaride.telemetry.VehicleUnlocked;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// Publishes each reading as a VehicleTelemetryReceived event, and an UNLOCKED reading also as a
// VehicleUnlocked event (RIA-54), in one transaction, so the synchronous listeners store the
// reading before the adapter acknowledges the message (QoS 1). The simulator keeps reporting
// UNLOCKED while the bike is ridden, so VehicleUnlocked repeats and its listeners treat repeats as
// normal. A reported fault is published as a VehicleFaultDetected event in its own transaction
// (RIA-97).
@Component
class TelemetryEventPublisher implements TelemetryReceiver {

  private final ApplicationEventPublisher events;

  TelemetryEventPublisher(ApplicationEventPublisher events) {
    this.events = events;
  }

  @Override
  @Transactional
  public void receive(TelemetryReading reading) {
    events.publishEvent(
        new VehicleTelemetryReceived(
            reading.vehicleCode(),
            reading.messageId(),
            reading.emittedAt(),
            reading.batteryPct(),
            reading.hubId(),
            reading.lockState().name(),
            reading.latitude(),
            reading.longitude()));
    if (reading.lockState() == LockState.UNLOCKED) {
      events.publishEvent(
          new VehicleUnlocked(reading.vehicleCode(), reading.messageId(), reading.emittedAt()));
    }
  }

  @Override
  @Transactional
  public void receiveFault(FaultReport report) {
    events.publishEvent(
        new VehicleFaultDetected(
            report.vehicleCode(),
            report.messageId(),
            report.emittedAt(),
            report.faultCode().name(),
            report.description()));
  }
}
