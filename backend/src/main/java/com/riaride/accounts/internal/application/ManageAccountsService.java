package com.riaride.accounts.internal.application;

import com.riaride.accounts.internal.domain.AccountAdministrationPolicy;
import com.riaride.accounts.internal.domain.Role;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * The admin's account operations (RIA-113): list accounts, give or take away staff roles, and
 * deactivate or reactivate an account. The rules are in AccountAdministrationPolicy; the accounts
 * live only in the identity provider, so nothing is stored here.
 */
@Service
public class ManageAccountsService {

  private final AccountDirectory directory;

  /** Creates the service over the identity provider's account directory. */
  public ManageAccountsService(AccountDirectory directory) {
    this.directory = directory;
  }

  /** Lists the accounts that match the search text, in pages of max from first. */
  public List<Account> list(String search, int first, int max) {
    return directory.search(search, first, max);
  }

  /** Sets the staff roles of an account as requested and returns the account as it is now. */
  public Account changeRoles(String actorId, String targetId, Set<Role> requestedRoles) {
    var account = directory.find(targetId).orElseThrow(AccountNotFoundException::new);
    var change =
        AccountAdministrationPolicy.planRoleChange(
            actorId, targetId, account.roles(), requestedRoles);
    if (change.isEmpty()) {
      return account;
    }
    directory.changeRoles(targetId, change);
    var roles = EnumSet.noneOf(Role.class);
    roles.addAll(account.roles());
    roles.removeAll(change.toRemove());
    roles.addAll(change.toAdd());
    return account.withRoles(roles);
  }

  /** Deactivates or reactivates an account and returns the account as it is now. */
  public Account changeStatus(String actorId, String targetId, boolean active) {
    AccountAdministrationPolicy.checkStatusChange(actorId, targetId, active);
    var account = directory.find(targetId).orElseThrow(AccountNotFoundException::new);
    directory.setActive(targetId, active);
    return account.withActive(active);
  }
}
