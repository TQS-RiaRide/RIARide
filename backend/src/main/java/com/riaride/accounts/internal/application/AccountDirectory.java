package com.riaride.accounts.internal.application;

import com.riaride.accounts.internal.domain.RoleChange;
import java.util.List;
import java.util.Optional;

/**
 * Port to the identity provider for account administration (RIA-113, RIA-1148, Keycloak Admin API).
 * Every method throws IdentityProviderUnavailableException when the identity provider cannot be
 * reached or answers with an error.
 */
public interface AccountDirectory {

  /**
   * The accounts whose username, name or email contains the search text (all when it is blank), in
   * pages of max from first.
   */
  List<Account> search(String search, int first, int max);

  /** Empty for an id that names no account. */
  Optional<Account> find(String id);

  /**
   * Creates an enabled account with its one role and, for a hotel manager, the hotel; the user must
   * change the temporary password at the first login. When it fails, no account that can log in is
   * left behind.
   *
   * @throws EmailAlreadyRegisteredException when the email already has an account
   * @throws IdentityRejectedException when the identity provider refuses the details
   */
  Account create(NewStaffAccount account);

  /** Gives and takes away the roles of the change on the account. */
  void changeRoles(String id, RoleChange change);

  /** A deactivated account can no longer log in, and its open sessions are ended. */
  void setActive(String id, boolean active);
}
