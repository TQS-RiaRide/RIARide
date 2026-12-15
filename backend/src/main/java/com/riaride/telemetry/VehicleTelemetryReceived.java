package com.riaride.telemetry;

import java.time.Duration;
import java.time.Instant;

/**
 * A telemetry reading for one vehicle, as the simulator reported it.
 *
 * <p>The fleet module keeps the latest vehicle state from it (architecture, section 5).
 *
 * @param vehicleCode the vehicle's code, from the MQTT topic
 * @param messageId the message's id, a UUID, used to ignore a redelivered message (RIA-58)
 * @param emittedAt when the simulator took the reading
 * @param batteryPct the battery level, in percent
 * @param hubId the hub the vehicle is at, a UUID, or {@code null} while it is ridden
 * @param lockState {@code LOCKED} or {@code UNLOCKED}
 * @param latitude the latitude, in degrees
 * @param longitude the longitude, in degrees
 */
public record VehicleTelemetryReceived(
    String vehicleCode,
    String messageId,
    Instant emittedAt,
    int batteryPct,
    String hubId,
    String lockState,
    double latitude,
    double longitude) {

  /**
   * How far ahead of the server clock a reading may be stamped (clock skew between the simulator
   * and the platform). A reading stamped further ahead comes from a wrong clock: the fleet ignores
   * it and the telemetry lag leaves it out (RIA-1159).
   */
  public static final Duration MAX_CLOCK_AHEAD = Duration.ofMinutes(1);

  /**
   * Tells whether the reading is stamped more than {@link #MAX_CLOCK_AHEAD} after the given
   * instant.
   *
   * @param now the server's current instant
   * @return {@code true} when the simulator's clock is too far ahead for this reading to be used
   */
  public boolean isStampedTooFarAhead(Instant now) {
    return emittedAt.isAfter(now.plus(MAX_CLOCK_AHEAD));
  }
}
