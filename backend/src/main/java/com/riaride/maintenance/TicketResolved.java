package com.riaride.maintenance;

import java.util.UUID;

/**
 * Event published when a technician closes a ticket linked to a guest's pass (RIA-114).
 *
 * <p>Published in the transaction of the close, so the passes module withholds the deposit if the
 * damage was attributed to the guest, or the close is rolled back with it.
 *
 * @param ticketId the closed ticket
 * @param passId the pass of the guest who used the bike before the ticket was opened
 * @param damageAttributedToGuest whether the technician attributed the damage to that guest
 */
public record TicketResolved(UUID ticketId, UUID passId, boolean damageAttributedToGuest) {}
