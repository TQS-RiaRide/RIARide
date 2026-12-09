package com.riaride.accounts.internal.domain;

import java.util.Set;

/** The roles to give and to take away on one account, worked out by AccountAdministrationPolicy. */
public record RoleChange(Set<Role> toAdd, Set<Role> toRemove) {

  /** Copies the sets, so the change cannot be altered afterwards. */
  public RoleChange {
    toAdd = Set.copyOf(toAdd);
    toRemove = Set.copyOf(toRemove);
  }

  /** Returns whether the change gives and takes away nothing. */
  public boolean isEmpty() {
    return toAdd.isEmpty() && toRemove.isEmpty();
  }
}
