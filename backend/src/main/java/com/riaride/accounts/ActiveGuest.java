package com.riaride.accounts;

import java.time.LocalDate;
import java.util.UUID;

/** A guest whose stay is active today (BR1): checked in, not ended; with its check-out date. */
public record ActiveGuest(UUID guestId, UUID stayId, LocalDate checkOut) {}
