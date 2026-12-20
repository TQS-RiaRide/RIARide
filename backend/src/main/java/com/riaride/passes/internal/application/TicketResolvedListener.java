package com.riaride.passes.internal.application;

import com.riaride.maintenance.TicketResolved;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// A technician closed a ticket linked to a guest's pass (RIA-114). Damage attributed to the guest
// withholds the deposit. The listener is synchronous, in the close's transaction: if the pass
// cannot be updated the close is rolled back, instead of the deposit being refunded by mistake.
@Component
class TicketResolvedListener {

  private final DepositSettlementService deposits;

  TicketResolvedListener(DepositSettlementService deposits) {
    this.deposits = deposits;
  }

  @EventListener
  void on(TicketResolved resolved) {
    if (resolved.damageAttributedToGuest()) {
      deposits.recordDamage(resolved.passId());
    }
  }
}
