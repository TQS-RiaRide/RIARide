package com.riaride.accounts.internal.web;

import com.riaride.accounts.internal.application.Account;
import com.riaride.accounts.internal.domain.Role;
import java.util.List;

// An account in the admin's account endpoints (RIA-113), with its platform roles in a fixed order.
record AccountResponse(
    String id, String username, String name, String email, boolean active, List<Role> roles) {

  static AccountResponse from(Account account) {
    return new AccountResponse(
        account.id(),
        account.username(),
        account.name(),
        account.email(),
        account.active(),
        account.roles().stream().sorted().toList());
  }
}
