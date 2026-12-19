package com.riaride.maintenance;

import java.util.UUID;

/**
 * Public API of the maintenance module for the trips module: the link between a ticket and the
 * guest's pass (RIA-114).
 *
 * <p>The maintenance module cannot read trips, so trips says which trip and pass used the bike
 * before the ticket was opened, and asks whether an open ticket still keeps a deposit held.
 */
public interface TicketPassLinks {

  /**
   * Links an open ticket to the trip and pass of the guest who used its bike.
   *
   * <p>The first link is kept; a closed or unknown ticket is not linked.
   *
   * @return whether this call linked the ticket
   * @throws IllegalArgumentException if the trip or the pass is null
   */
  boolean link(UUID ticketId, UUID tripId, UUID passId);

  /** Returns whether an open ticket is linked to the pass, so its deposit stays held. */
  boolean hasOpenTicketLinkedTo(UUID passId);
}
