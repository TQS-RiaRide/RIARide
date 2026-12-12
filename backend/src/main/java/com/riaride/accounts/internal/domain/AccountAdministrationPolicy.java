package com.riaride.accounts.internal.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * What an admin may change on an account (RIA-113). Only the staff roles operator, technician and
 * admin are given or taken away; guest comes with a stay and hotel manager with a hotel, so they
 * are left as they are. An admin can never remove their own admin role or deactivate their own
 * account, so there is always someone who can undo a change.
 */
public final class AccountAdministrationPolicy {

  public static final Set<Role> ASSIGNABLE_ROLES =
      Set.copyOf(EnumSet.of(Role.OPERATOR, Role.TECHNICIAN, Role.ADMIN));

  private AccountAdministrationPolicy() {}

  /**
   * Works out the roles to give and take away so the account ends up with the requested staff
   * roles; refuses a role that is not assignable and an admin removing their own admin role.
   */
  public static RoleChange planRoleChange(
      String actorId, String targetId, Set<Role> currentRoles, Set<Role> requestedRoles) {
    requestedRoles.stream()
        .filter(role -> !ASSIGNABLE_ROLES.contains(role))
        .findFirst()
        .ifPresent(role -> {
          throw new RoleNotAssignableException(role);
        });
    var toAdd = EnumSet.noneOf(Role.class);
    requestedRoles.stream().filter(role -> !currentRoles.contains(role)).forEach(toAdd::add);
    var toRemove = EnumSet.noneOf(Role.class);
    currentRoles.stream()
        .filter(ASSIGNABLE_ROLES::contains)
        .filter(role -> !requestedRoles.contains(role))
        .forEach(toRemove::add);
    if (actorId.equals(targetId) && toRemove.contains(Role.ADMIN)) {
      throw new SelfLockoutException("An admin cannot remove their own admin role");
    }
    return new RoleChange(toAdd, toRemove);
  }

  /** Refuses an admin deactivating their own account. */
  public static void checkStatusChange(String actorId, String targetId, boolean active) {
    if (!active && actorId.equals(targetId)) {
      throw new SelfLockoutException("An admin cannot deactivate their own account");
    }
  }
}
