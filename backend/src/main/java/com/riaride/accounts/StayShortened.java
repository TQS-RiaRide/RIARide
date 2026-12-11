package com.riaride.accounts;

import java.time.LocalDate;
import java.util.UUID;

/**
 * The hotel checked a guest out early (RIA-1147): their stay now ends with the given day.
 *
 * <p>Published inside the transaction that changes the stay, so a synchronous listener changes its
 * own data in the same transaction.
 */
public record StayShortened(UUID guestId, LocalDate checkOut) {}
