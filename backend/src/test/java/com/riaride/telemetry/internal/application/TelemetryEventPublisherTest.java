package com.riaride.telemetry.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.telemetry.VehicleFaultDetected;
import com.riaride.telemetry.VehicleTelemetryReceived;
import com.riaride.telemetry.VehicleUnlocked;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

// Unit test (Surefire): the inbound telemetry port publishes each reading as the module's events,
// whatever adapter delivered it, so replacing the simulator never changes this logic.
class TelemetryEventPublisherTest {

  private static final String VEHICLE = "EB-601";
  private static final String MESSAGE_ID = "3f6c1d2e-7a4b-4c1d-9e2f-0a1b2c3d4e5f";
  private static final Instant EMITTED_AT = Instant.parse("2026-11-30T10:00:05.123Z");
  private static final String HUB = "ded64655-0ca3-5c5c-9dd8-c641407a63c5";
  private static final double LAT = 40.6405;
  private static final double LON = -8.6538;

  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private final TelemetryReceiver receiver = new TelemetryEventPublisher(events);

  private static TelemetryReading docked() {
    return new TelemetryReading(
        VEHICLE, MESSAGE_ID, EMITTED_AT, 64, HUB, LockState.LOCKED, LAT, LON);
  }

  private static TelemetryReading ridden() {
    return new TelemetryReading(
        VEHICLE, MESSAGE_ID, EMITTED_AT, 64, null, LockState.UNLOCKED, LAT, LON);
  }

  @Requirement("RIA-59")
  @Test
  void shouldPublishAReadingAsVehicleTelemetryReceived() {
    receiver.receive(docked());

    verify(events)
        .publishEvent(
            new VehicleTelemetryReceived(
                VEHICLE, MESSAGE_ID, EMITTED_AT, 64, HUB, "LOCKED", LAT, LON));
  }

  @Requirement("RIA-54")
  @Test
  void shouldAlsoPublishVehicleUnlockedWhenTheReadingIsUnlocked() {
    receiver.receive(ridden());

    var published = ArgumentCaptor.forClass(Object.class);
    verify(events, times(2)).publishEvent(published.capture());
    assertThat(published.getAllValues())
        .containsExactly(
            new VehicleTelemetryReceived(
                VEHICLE, MESSAGE_ID, EMITTED_AT, 64, null, "UNLOCKED", LAT, LON),
            new VehicleUnlocked(VEHICLE, MESSAGE_ID, EMITTED_AT));
  }

  @Requirement("RIA-54")
  @Test
  void shouldNotPublishVehicleUnlockedWhenTheReadingIsLocked() {
    receiver.receive(docked());

    verify(events, never()).publishEvent(any(VehicleUnlocked.class));
  }

  // The simulator keeps reporting UNLOCKED while the bike is ridden; listeners treat repeats as
  // normal, so each reading is published.
  @Requirement("RIA-54")
  @Test
  void shouldPublishVehicleUnlockedForEveryRepeatedUnlockedReading() {
    receiver.receive(ridden());
    receiver.receive(ridden());

    verify(events, times(2)).publishEvent(any(VehicleUnlocked.class));
  }

  // A listener that fails (database down) must reach the adapter, so the transaction rolls back and
  // no unlock is confirmed for a reading that was not stored.
  @Requirement("RIA-54")
  @Test
  void shouldPropagateAListenerFailureWithoutPublishingVehicleUnlocked() {
    doThrow(new IllegalStateException("db down"))
        .when(events)
        .publishEvent(any(VehicleTelemetryReceived.class));

    assertThatThrownBy(() -> receiver.receive(ridden())).isInstanceOf(IllegalStateException.class);
    verify(events, never()).publishEvent(any(VehicleUnlocked.class));
  }

  // A fault is its own event: it is not a reading, so no VehicleTelemetryReceived goes with it.
  @Requirement("RIA-97")
  @Test
  void shouldPublishFaultAsVehicleFaultDetected() {
    var id = UUID.fromString("0b8f6c1e-5d2a-4f3b-8c7d-1e2f3a4b5c6d");

    receiver.receiveFault(
        new FaultReport(
            "EB-921", id, EMITTED_AT, FaultCode.BRAKES, "Brake lever does not respond"));

    verify(events)
        .publishEvent(
            new VehicleFaultDetected(
                "EB-921", id, EMITTED_AT, "BRAKES", "Brake lever does not respond"));
    verify(events, never()).publishEvent(any(VehicleTelemetryReceived.class));
    verify(events, times(1)).publishEvent(any(Object.class));
  }
}
