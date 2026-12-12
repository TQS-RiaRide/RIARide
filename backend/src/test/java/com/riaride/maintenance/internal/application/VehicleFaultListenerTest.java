package com.riaride.maintenance.internal.application;

import static org.mockito.Mockito.verify;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.telemetry.VehicleFaultDetected;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): the listener hands each fault event to the ticket service (RIA-97).
@ExtendWith(MockitoExtension.class)
class VehicleFaultListenerTest {

  @Mock private FaultTicketService tickets;

  @Test
  @Requirement("RIA-97")
  void shouldOpenTicketForEachFaultEvent() {
    var message = UUID.fromString("00000000-0000-0000-0000-00000000fa01");
    var listener = new VehicleFaultListener(tickets);

    listener.on(
        new VehicleFaultDetected(
            "EB-901", message, FixedClockConfiguration.NOW, "BRAKES", "Brake pressure low"));

    verify(tickets).openForFault("EB-901", message, "BRAKES", "Brake pressure low");
  }
}
