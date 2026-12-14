package com.riaride.fleet.internal.application;

import com.riaride.fleet.internal.domain.BatteryLevel;
import com.riaride.fleet.internal.domain.LockState;
import com.riaride.fleet.internal.domain.TelemetryReading;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import com.riaride.telemetry.VehicleTelemetryReceived;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// Keeps each vehicle's latest telemetry state: the battery (RIA-59), so BR12 decides bookability
// on the current reading, and the lock state, position and reported hub (RIA-58). It never changes
// the lifecycle status, and Vehicle.recordTelemetry ignores repeated, older and far-future
// readings. The MQTT adapter has already checked that the ids are UUIDs and the lock state is
// known. A docked bike locked at another hub (for example after the simulator restarted with its
// own fleet file) is sent back to the hub the platform has it at, once the reading commits
// (RIA-1135); every such reading sends it again, so a lost command is repeated.
//
// A synchronous @EventListener, not an @ApplicationModuleListener after commit: the reading must be
// stored before the MQTT message is acknowledged (architecture README, section 4, exception to the
// communication rule).
@Component
class VehicleTelemetryListener {

  private static final Logger log = LoggerFactory.getLogger(VehicleTelemetryListener.class);

  private final VehicleRepository vehicles;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  VehicleTelemetryListener(
      VehicleRepository vehicles, ApplicationEventPublisher events, Clock clock) {
    this.vehicles = vehicles;
    this.events = events;
    this.clock = clock;
  }

  // In the publisher's transaction: the reading is stored before the MQTT message is acknowledged.
  // The row is locked: the update writes the whole vehicle, so without the lock a reading would
  // put back the status it read and undo a reservation made in the meantime (RIA-54). Lock order
  // on this path is vehicle, then trip; starting a trip locks only the vehicle. An unknown vehicle
  // is logged at DEBUG: the simulator's demo fleet publishes every 5 s, also for bikes that no
  // operator has registered (RIA-57).
  @EventListener
  @Transactional
  void on(VehicleTelemetryReceived reading) {
    var now = clock.instant();
    vehicles
        .findByCodeForUpdate(reading.vehicleCode())
        .ifPresentOrElse(
            vehicle -> {
              if (reading.emittedAt().isAfter(now.plus(Vehicle.MAX_CLOCK_AHEAD))) {
                // Warn: the simulator's clock is wrong, and its readings are dropped (RIA-1159).
                log.warn(
                    "Telemetry for vehicle {} stamped {}, more than {} s ahead of the server clock;"
                        + " ignored",
                    vehicle.getCode(),
                    reading.emittedAt(),
                    Vehicle.MAX_CLOCK_AHEAD.toSeconds());
              }
              vehicle.recordTelemetry(toReading(reading), now);
              if (vehicle.isLockedAtAnotherHub()) {
                // Debug: every reading of a misplaced bike sends LOCK again until it is docked.
                log.debug(
                    "Vehicle {} reports another hub than its own; sending LOCK at its hub",
                    vehicle.getCode());
                events.publishEvent(new MisplacedVehicle(vehicle.getCode(), vehicle.getHubId()));
              }
            },
            () -> log.debug("Telemetry for unknown vehicle {} ignored", reading.vehicleCode()));
  }

  private static TelemetryReading toReading(VehicleTelemetryReceived reading) {
    return new TelemetryReading(
        UUID.fromString(reading.messageId()),
        reading.emittedAt(),
        BatteryLevel.of(reading.batteryPct()),
        LockState.valueOf(reading.lockState()),
        reading.hubId() == null ? null : UUID.fromString(reading.hubId()),
        reading.latitude(),
        reading.longitude());
  }
}
