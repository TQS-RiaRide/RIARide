package com.riaride.accounts.internal.application;

import com.riaride.accounts.internal.domain.Role;
import java.util.Set;

/**
 * A user account as the admin sees it (RIA-113): the identity provider's user with its direct
 * platform roles. The email may be null for staff created without one.
 */
public record Account(
    String id, String username, String name, String email, boolean active, Set<Role> roles) {

  /** Copies the roles, so the account cannot be changed from outside. */
  public Account {
    roles = Set.copyOf(roles);
  }

  Account withRoles(Set<Role> newRoles) {
    return new Account(id, username, name, email, active, newRoles);
  }

  Account withActive(boolean newActive) {
    return new Account(id, username, name, email, newActive, roles);
  }
}
