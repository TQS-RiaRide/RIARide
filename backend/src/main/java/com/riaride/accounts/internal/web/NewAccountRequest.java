package com.riaride.accounts.internal.web;

import com.riaride.accounts.internal.application.NewAccountCommand;
import com.riaride.accounts.internal.domain.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

// The account an admin asks for (RIA-1148). These are the only fields read: any other in the body
// is
// ignored, and the password is never the caller's. hotelId is for a hotel manager only. toString
// hides the personal data.
record NewAccountRequest(
    @NotBlank @Size(max = 100) String firstName,
    @NotBlank @Size(max = 100) String lastName,
    @NotBlank @Email @Size(max = 254) String email,
    @NotNull Role role,
    UUID hotelId) {

  NewAccountCommand toCommand() {
    return new NewAccountCommand(firstName, lastName, email, role, hotelId);
  }

  @Override
  public String toString() {
    return "NewAccountRequest[role=" + role + ", hotelId=" + hotelId + "]";
  }
}
