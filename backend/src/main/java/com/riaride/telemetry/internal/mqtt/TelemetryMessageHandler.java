package com.riaride.telemetry.internal.mqtt;

import com.riaride.telemetry.internal.application.FaultReport;
import com.riaride.telemetry.internal.application.TelemetryReceiver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Hands each telemetry message or fault event (RIA-97) to the telemetry port, which publishes it in
// one transaction, so the reading is stored before the message is acknowledged (QoS 1). A message
// that is not a valid reading is logged and dropped: redelivering it would fail again. A failure
// inside the port is thrown on to the subscriber, except for a fault, which is retried first.
class TelemetryMessageHandler {

  private static final Logger log = LoggerFactory.getLogger(TelemetryMessageHandler.class);

  private static final String EVENTS_SUFFIX = "/events";
  private static final int FAULT_ATTEMPTS = 3;

  private final TelemetryMessageMapper mapper;
  private final FaultMessageMapper faultMapper;
  private final TelemetryReceiver receiver;

  TelemetryMessageHandler(
      TelemetryMessageMapper mapper, FaultMessageMapper faultMapper, TelemetryReceiver receiver) {
    this.mapper = mapper;
    this.faultMapper = faultMapper;
    this.receiver = receiver;
  }

  void handle(String topic, byte[] payload) {
    var isFault = topic != null && topic.endsWith(EVENTS_SUFFIX);
    try {
      if (isFault) {
        receiveFault(topic, faultMapper.map(topic, payload));
      } else {
        receiver.receive(mapper.map(topic, payload));
      }
    } catch (InvalidTelemetryMessageException invalid) {
      // The payload is not logged: it is not ours to trust or to keep.
      log.warn(
          "Invalid {} on {} dropped: {}",
          isFault ? "fault event" : "telemetry message",
          LogSafeTopic.of(topic),
          invalid.getMessage());
    }
  }

  // A fault is published once, so a failure while handling it is retried at once, without waiting:
  // the Paho callback thread must not sleep. Retrying is safe, as the ticket service skips a
  // message id it has stored. After the last attempt the fault is logged for the operator and the
  // message is acknowledged.
  private void receiveFault(String topic, FaultReport report) {
    for (var attempt = 1; ; attempt++) {
      try {
        receiver.receiveFault(report);
        return;
      } catch (RuntimeException failed) {
        if (attempt == FAULT_ATTEMPTS) {
          log.error(
              "Fault {} ({}) on {} failed after {} attempts: no ticket was opened, so open it by"
                  + " hand",
              report.messageId(),
              report.faultCode(),
              LogSafeTopic.of(topic),
              FAULT_ATTEMPTS,
              failed);
          return;
        }
      }
    }
  }
}
