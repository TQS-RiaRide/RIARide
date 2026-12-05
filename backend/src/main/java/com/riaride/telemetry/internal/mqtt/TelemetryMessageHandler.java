package com.riaride.telemetry.internal.mqtt;

import com.riaride.telemetry.internal.application.TelemetryReceiver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Hands each telemetry message to the telemetry port, which publishes it in one transaction, so the
// reading is stored before the message is acknowledged (QoS 1). A message that is not a valid
// reading is logged and dropped: redelivering it would fail again. A failure inside the port is
// thrown on to the subscriber.
class TelemetryMessageHandler {

  private static final Logger log = LoggerFactory.getLogger(TelemetryMessageHandler.class);

  private final TelemetryMessageMapper mapper;
  private final TelemetryReceiver receiver;

  TelemetryMessageHandler(TelemetryMessageMapper mapper, TelemetryReceiver receiver) {
    this.mapper = mapper;
    this.receiver = receiver;
  }

  void handle(String topic, byte[] payload) {
    try {
      receiver.receive(mapper.map(topic, payload));
    } catch (InvalidTelemetryMessageException invalid) {
      // The payload is not logged: it is not ours to trust or to keep.
      log.warn(
          "Invalid telemetry message on {} dropped: {}",
          LogSafeTopic.of(topic),
          invalid.getMessage());
    }
  }
}
