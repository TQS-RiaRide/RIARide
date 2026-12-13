package com.riaride.fleet.internal.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.telemetry.VehicleCommands;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): a docked bike locked at another hub is sent LOCK with the hub the platform
// has it at, so the simulator docks it there and its next reading names that hub (RIA-1135). That
// it goes out over MQTT is checked in TripCommandsOverMqttIT.
class MisplacedVehicleSenderTest {

  private static final UUID HUB = UUID.fromString("ded64655-0ca3-5c5c-9dd8-c641407a63c5");

  private final VehicleCommands commands = mock(VehicleCommands.class);
  private final MisplacedVehicleSender sender = new MisplacedVehicleSender(commands);

  @Requirement("RIA-58")
  @Test
  void shouldLockTheBikeAtTheHubThePlatformHasItAt() {
    sender.on(new MisplacedVehicle("EB-601", HUB));

    verify(commands).lock("EB-601", HUB.toString());
  }

  // The reading is already stored; a command that cannot be sent must not stop the telemetry
  // thread. The next reading sends it again.
  @Requirement("RIA-58")
  @Test
  void shouldNotFailWhenTheCommandCannotBeSent() {
    doThrow(new IllegalStateException("broker down")).when(commands).lock(any(), any());

    assertThatCode(() -> sender.on(new MisplacedVehicle("EB-601", HUB))).doesNotThrowAnyException();
  }
}
