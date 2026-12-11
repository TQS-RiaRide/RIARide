package com.riaride.accounts;

import java.util.UUID;

/**
 * The hotel is cancelling the stay of a guest who has signed up (RIA-1147).
 *
 * <p>Published inside the transaction that cancels the stay. A synchronous listener refuses the
 * cancellation by throwing, which rolls it back.
 */
public record StayCancelled(UUID guestId) {}
