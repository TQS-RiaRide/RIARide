package com.riaride.telemetry.internal.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.telemetry.internal.application.FaultCode;
import com.riaride.telemetry.internal.application.FaultReport;
import com.riaride.telemetry.internal.application.LockState;
import com.riaride.telemetry.internal.application.TelemetryReading;
import com.riaride.telemetry.internal.application.TelemetryReceiver;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.json.JsonMapper;

// Unit test (Surefire): the MQTT adapter hands each valid telemetry message to the telemetry port;
// a message that is not a valid reading is dropped, so it never stops the subscription. What the
// port publishes is TelemetryEventPublisherTest's concern.
@ExtendWith(OutputCaptureExtension.class)
class TelemetryMessageHandlerTest {

  private static final String TOPIC = "riaride/vehicles/EB-601/telemetry";

  private final TelemetryReceiver receiver = mock(TelemetryReceiver.class);
  private final TelemetryMessageHandler handler =
      new TelemetryMessageHandler(
          new TelemetryMessageMapper(JsonMapper.builder().build()),
          new FaultMessageMapper(JsonMapper.builder().build()),
          receiver);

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

  private static final String EVENTS_TOPIC = "riaride/vehicles/EB-601/events";
  private static final String FAULT =
      """
      {"messageId": "7b1e5c3a-2d4f-4a6b-8c9d-1e2f3a4b5c6d", "emittedAt": "2026-12-06T09:30:00Z",
       "faultCode": "BRAKES", "description": "Rear brake does not grip"}
      """;

  @Requirement("RIA-97")
  @Test
  void shouldSendEventsTopicToReceiveFault() {
    handler.handle(EVENTS_TOPIC, TelemetryMessageMapperTest.payload(FAULT));

    verify(receiver)
        .receiveFault(
            new FaultReport(
                "EB-601",
                java.util.UUID.fromString("7b1e5c3a-2d4f-4a6b-8c9d-1e2f3a4b5c6d"),
                Instant.parse("2026-12-06T09:30:00Z"),
                FaultCode.BRAKES,
                "Rear brake does not grip"));
    verify(receiver, never()).receive(any());
  }

  @Requirement("RIA-97")
  @Test
  void shouldStillSendTelemetryTopicToReceive() {
    handler.handle(
        TOPIC, TelemetryMessageMapperTest.payload(TelemetryMessageMapperTest.DOCKED_READING));

    verify(receiver).receive(any());
    verify(receiver, never()).receiveFault(any());
  }

  @Requirement("RIA-97")
  @Test
  void shouldDropInvalidFaultWithoutCallingThePort() {
    var unknownCode = FAULT.replace("BRAKES", "ENGINE");

    assertThatCode(
            () -> handler.handle(EVENTS_TOPIC, TelemetryMessageMapperTest.payload(unknownCode)))
        .doesNotThrowAnyException();

    verify(receiver, never()).receiveFault(any());
  }

  // RIA-3834: the log of a dropped fault event names a fault event, not telemetry.
  @Test
  void shouldNameAFaultEventInTheWarningOfADroppedFault(CapturedOutput output) {
    handler.handle(EVENTS_TOPIC, TelemetryMessageMapperTest.payload("{not json"));
    handler.handle(TOPIC, TelemetryMessageMapperTest.payload("{not json"));

    assertThat(output.getAll())
        .contains("Invalid fault event on riaride/vehicles/EB-601/events dropped")
        .contains("Invalid telemetry message on riaride/vehicles/EB-601/telemetry dropped");
  }

  @Requirement("RIA-97")
  @Test
  void shouldRetryFaultThatFailsOnceAndHandleItOnce() {
    doThrow(new IllegalStateException("database down"))
        .doNothing()
        .when(receiver)
        .receiveFault(any());

    assertThatCode(() -> handler.handle(EVENTS_TOPIC, TelemetryMessageMapperTest.payload(FAULT)))
        .doesNotThrowAnyException();

    verify(receiver, times(2)).receiveFault(any());
  }

  @Requirement("RIA-97")
  @Test
  void shouldGiveUpOnFaultAfterThreeAttemptsWithoutThrowing(CapturedOutput output) {
    doThrow(new IllegalStateException("database down")).when(receiver).receiveFault(any());

    assertThatCode(() -> handler.handle(EVENTS_TOPIC, TelemetryMessageMapperTest.payload(FAULT)))
        .doesNotThrowAnyException();

    verify(receiver, times(3)).receiveFault(any());
    assertThat(output.getOut())
        .contains("7b1e5c3a-2d4f-4a6b-8c9d-1e2f3a4b5c6d")
        .contains("BRAKES")
        .contains("by hand")
        .doesNotContain("Rear brake does not grip");
  }

  @Requirement("RIA-97")
  @Test
  void shouldNotRetryAFailedTelemetryReading() {
    doThrow(new IllegalStateException("database down")).when(receiver).receive(any());

    assertThatThrownBy(() ->
            handler.handle(
                TOPIC,
                TelemetryMessageMapperTest.payload(TelemetryMessageMapperTest.DOCKED_READING)))
        .isInstanceOf(IllegalStateException.class);

    verify(receiver, times(1)).receive(any());
  }
}
