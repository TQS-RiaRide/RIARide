package com.riaride.telemetry.internal.mqtt;

import com.riaride.telemetry.VehicleRegistrations;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Used when riaride.telemetry.mqtt.enabled=false: registrations are dropped, so the modules that
// announce vehicles still start.
class DisabledVehicleRegistrations implements VehicleRegistrations {

  private static final Logger log = LoggerFactory.getLogger(DisabledVehicleRegistrations.class);

  @Override
  public void announce(String vehicleCode, String hubId, double latitude, double longitude) {
    log.debug("MQTT is turned off; registration of vehicle {} dropped", vehicleCode);
  }
}
