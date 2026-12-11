package com.riaride.accounts.internal.application;

import com.riaride.accounts.internal.domain.Role;
import java.util.UUID;

/**
 * The account to create in the identity provider (RIA-1148), already checked; {@code toString}
 * hides the temporary password and the personal data.
 */
public record NewStaffAccount(
    String email,
    String firstName,
    String lastName,
    Role role,
    UUID hotelId,
    String temporaryPassword) {

  @Override
  public String toString() {
    return "NewStaffAccount[role=" + role + ", hotelId=" + hotelId + "]";
  }
}
