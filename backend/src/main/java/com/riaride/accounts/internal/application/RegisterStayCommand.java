package com.riaride.accounts.internal.application;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A request to register a guest's stay at check-in.
 *
 * @param hotelId the hotel of the stay
 * @param guestName the guest's name
 * @param checkIn the check-in date
 * @param checkOut the check-out date, which must be after the check-in date
 */
public record RegisterStayCommand(
    UUID hotelId, String guestName, LocalDate checkIn, LocalDate checkOut) {}
