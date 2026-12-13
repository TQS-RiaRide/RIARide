package com.riaride.observability;

import io.micrometer.tracing.Tracer;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The trace id of the request being handled. Micrometer Tracing gives every request one and puts it
 * on every log line of that request, so the id in an error response finds its logs in Loki.
 */
@Component
public class TraceIds {

  private final ObjectProvider<Tracer> tracer;

  TraceIds(ObjectProvider<Tracer> tracer) {
    this.tracer = tracer;
  }

  /**
   * The current trace id.
   *
   * @return the id, or empty outside a traced request or with tracing off
   */
  public Optional<String> current() {
    var current = tracer.getIfAvailable();
    if (current == null || current.currentSpan() == null) {
      return Optional.empty();
    }
    return Optional.of(current.currentSpan().context().traceId());
  }
}
