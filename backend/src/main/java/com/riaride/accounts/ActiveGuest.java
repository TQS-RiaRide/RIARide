package com.riaride.accounts;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A guest whose stay is active today (BR1): checked in, not ended; with its hotel and check-out
 * date.
 */
public record ActiveGuest(UUID guestId, UUID stayId, UUID hotelId, LocalDate checkOut) {}
