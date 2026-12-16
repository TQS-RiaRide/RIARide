package com.riaride.accounts.internal.application;

import com.riaride.accounts.internal.domain.Role;
import java.util.UUID;

/**
 * The account an admin asks for (RIA-1148); hotelId is the hotel of a hotel manager, otherwise
 * null.
 */
public record NewAccountCommand(
    String firstName, String lastName, String email, Role role, UUID hotelId) {}
