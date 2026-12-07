package com.riaride.passes;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Public API of the passes module for the trips module (RIA-54). */
public interface PassUsage {

  /**
   * Finds the guest's pass, if it can be used for a trip now.
   *
   * <p>A usable pass is paid and not active yet (BR4), or active and not past its end.
   */
  Optional<UsablePass> findUsablePass(UUID guestId);

  /**
   * Tells whether the pass is the guest's, whatever its status (RIA-90).
   *
   * <p>A guest can thus still read their own booking once the pass has expired or closed.
   */
  boolean belongsTo(UUID passId, UUID guestId);

  /**
   * Tells whether the pass can still take a trip that starts at the given time.
   *
   * <p>Telemetry confirmed the unlock, but the pass may have changed meanwhile. Locks the pass
   * until the caller's transaction ends, so it cannot change before {@link #activateOnFirstTrip}.
   * Must be called inside a transaction, which it joins.
   */
  boolean canStartTrip(UUID passId, Instant at);

  /**
   * Activates the pass on its first confirmed trip (BR4).
   *
   * <p>Later trips keep the first activation time. Must be called inside a transaction, which it
   * joins.
   *
   * @throws IllegalStateException if the pass no longer exists, or is neither paid nor active
   */
  void activateOnFirstTrip(UUID passId, Instant at);

  /**
   * Returns the limits of an ended trip's overtime (RIA-88): when the pass expires and the stay
   * ends.
   *
   * @throws IllegalStateException if the pass no longer exists
   */
  PassLimits limitsOf(UUID passId);

  /**
   * Closes the pass if it has ended by the given time (BR8, BR9, RIA-89).
   *
   * <p>The pass closes after the trip that ran past its end, or with no trip in progress. Locks the
   * pass, after any trip the caller has locked. Must be called inside a transaction, which it
   * joins.
   *
   * @return {@code true} only when this call closed the pass
   * @throws IllegalStateException if the pass no longer exists
   */
  boolean closeIfEnded(UUID passId, Instant at);

  /**
   * Returns the ids of the open passes that have ended by the given time (RIA-89).
   *
   * <p>These are active passes past their expiry, which may still have a trip in progress, and paid
   * passes never used whose stay has ended.
   */
  List<UUID> findEndedPasses(Instant at);
}
