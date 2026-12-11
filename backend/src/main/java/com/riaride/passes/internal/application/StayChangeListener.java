package com.riaride.passes.internal.application;

import com.riaride.accounts.StayCancelled;
import com.riaride.accounts.StayHasPassException;
import com.riaride.accounts.StayShortened;
import com.riaride.passes.internal.domain.PassStatus;
import com.riaride.passes.internal.persistence.PassRepository;
import java.time.Clock;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// Applies a change of a stay to the guest's pass (RIA-1147). The listeners are synchronous on
// purpose: they run in the transaction that changes the stay, so both change or neither does, and
// a cancellation can be refused.
//
// An early check-out needs nothing else: the pass then ends with the stay, EndedPassClosingJob
// closes it, DepositRefundJob settles its deposit (BR5), and a trip still in progress is charged
// overtime from the new end (BR9).
@Component
class StayChangeListener {

  private final PassRepository passes;
  private final Clock clock;

  StayChangeListener(PassRepository passes, Clock clock) {
    this.passes = passes;
    this.clock = clock;
  }

  // A closed pass has already ended, so only the open one changes.
  @EventListener
  void on(StayShortened stay) {
    passes
        .findByGuestIdAndStatusInForUpdate(stay.guestId(), PassStatus.OPEN)
        .ifPresent(pass -> pass.endStayNoLaterThan(StayEnd.of(stay.checkOut(), clock.getZone())));
  }

  // The platform cannot refund the price of a pass, so a stay with one is not cancelled. A pass
  // still being paid counts too: its card may already have been charged.
  @EventListener
  void on(StayCancelled stay) {
    if (passes.existsByGuestId(stay.guestId())) {
      throw new StayHasPassException();
    }
  }
}
