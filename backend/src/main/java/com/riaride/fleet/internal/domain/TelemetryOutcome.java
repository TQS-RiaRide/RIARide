package com.riaride.fleet.internal.domain;

/** What {@link Vehicle#recordTelemetry} did with a telemetry reading (RIA-58, RIA-1159). */
public enum TelemetryOutcome {
  /** The reading is now the vehicle's latest state. */
  APPLIED,
  /** The message was already applied (a QoS 1 redelivery); nothing changed. */
  REPEATED,
  /** The reading is older than the last one applied; nothing changed. */
  OUT_OF_ORDER,
  /**
   * The reading is stamped more than {@link Vehicle#MAX_CLOCK_AHEAD} after the server's now, so the
   * simulator's clock is wrong; nothing changed.
   */
  AHEAD_OF_CLOCK
}
