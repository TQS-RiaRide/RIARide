package com.riaride.accounts;

import java.util.List;

/**
 * Public API of the accounts module for the maintenance module (RIA-93): whether a user of the
 * platform may be given maintenance tickets.
 *
 * <p>Technicians live in Keycloak only, with the TECHNICIAN realm role, so every call asks the
 * identity provider and sees a role given or removed at once. The call is an HTTP request: callers
 * make it outside their database transactions.
 */
public interface TechnicianDirectory {

  /**
   * Tells whether the user is an existing, enabled user with the TECHNICIAN realm role among their
   * effective roles (given directly, through a group or through a composite role).
   *
   * @return false for an id that is not a canonical lowercase UUID, an unknown user, a disabled
   *     user or a user without the role
   * @throws TechnicianDirectoryUnavailableException when the identity provider cannot answer
   */
  boolean isTechnician(String userId);

  /**
   * Lists the enabled users with the TECHNICIAN realm role, given directly or through a group,
   * ordered by name: the list an operator picks from.
   *
   * <p>A role given only through a composite role, or through a group to the members of its
   * subgroups, is not listed, since Keycloak lists neither.
   *
   * @throws TechnicianDirectoryUnavailableException when the identity provider cannot answer
   */
  List<Technician> technicians();
}
