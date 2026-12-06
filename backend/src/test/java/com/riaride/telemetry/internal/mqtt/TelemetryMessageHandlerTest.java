package com.riaride.telemetry.internal.mqtt;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.telemetry.internal.application.LockState;
import com.riaride.telemetry.internal.application.TelemetryReading;
import com.riaride.telemetry.internal.application.TelemetryReceiver;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

// Unit test (Surefire): the MQTT adapter hands each valid telemetry message to the telemetry port;
// a message that is not a valid reading is dropped, so it never stops the subscription. What the
// port publishes is TelemetryEventPublisherTest's concern.
class TelemetryMessageHandlerTest {

  private static final String TOPIC = "riaride/vehicles/EB-601/telemetry";

  private final TelemetryReceiver receiver = mock(TelemetryReceiver.class);
  private final TelemetryMessageHandler handler =
      new TelemetryMessageHandler(
          new TelemetryMessageMapper(JsonMapper.builder().build()), receiver);

  @Requirement("RIA-59")
  @Test
  void shouldPassAValidReadingToTheReceiver() {
    handler.handle(
        TOPIC, TelemetryMessageMapperTest.payload(TelemetryMessageMapperTest.DOCKED_READING));

    verify(receiver)
        .receive(
            new TelemetryReading(
                "EB-601",
                "3f6c1d2e-7a4b-4c1d-9e2f-0a1b2c3d4e5f",
                Instant.parse("2026-11-30T10:00:05.123Z"),
                18,
                "ded64655-0ca3-5c5c-9dd8-c641407a63c5",
                LockState.LOCKED,
                40.6405,
                -8.6538));
  }

  @Requirement("RIA-59")
  @Test
  void shouldDropAMessageThatIsNotAValidReading() {
    assertThatCode(() -> handler.handle(TOPIC, TelemetryMessageMapperTest.payload("not json")))
        .doesNotThrowAnyException();

    verify(receiver, never()).receive(any());
  }

  @Requirement("RIA-59")
  @Test
  void shouldDropAMessageWithAnUnknownLockState() {
    var parked = TelemetryMessageMapperTest.DOCKED_READING.replace("\"LOCKED\"", "\"PARKED\"");

    assertThatCode(() -> handler.handle(TOPIC, TelemetryMessageMapperTest.payload(parked)))
        .doesNotThrowAnyException();

    verify(receiver, never()).receive(any());
  }
}
