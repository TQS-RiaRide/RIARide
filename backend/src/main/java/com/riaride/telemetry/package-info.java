// Telemetry: the platform's one integration interface to the simulator (guidelines 4.4, ADR 0006).
// Three ports: readings and fault reports come in through TelemetryReceiver (internal.application),
// which publishes them as this package's events; commands go out through VehicleCommands, and the
// vehicles that exist through VehicleRegistrations. The MQTT adapter in internal.mqtt is the only
// code that knows MQTT and the simulator's message formats: it parses each message, calls
// TelemetryReceiver and implements the two outbound ports.
// Replacing the simulator means replacing that adapter, with no change to the ports or to other
// modules; TelemetryAdapterBoundaryTests enforces this. Only this package is public; everything
// under internal is the module's own.
@org.springframework.modulith.ApplicationModule(displayName = "Telemetry")
package com.riaride.telemetry;
