package com.riaride.fleet.internal.application;

import static org.mockito.Mockito.verify;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.telemetry.VehicleCommands;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire), RIA-3822: after a battery swap commits, VehicleBatterySwapAnnouncer sends
// the fire-and-forget SWAP_BATTERY command through the VehicleCommands port.
@ExtendWith(MockitoExtension.class)
class VehicleBatterySwapAnnouncerTest {

  @Mock private VehicleCommands commands;

  @Requirement("RIA-3822")
  @Test
  void shouldSendSwapBatteryCommandForTheVehicle() {
    var announcer = new VehicleBatterySwapAnnouncer(commands);

    announcer.on(new VehicleBatterySwapped("EB-951"));

    verify(commands).swapBattery("EB-951");
  }
}
