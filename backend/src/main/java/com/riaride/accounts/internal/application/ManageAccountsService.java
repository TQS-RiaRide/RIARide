package com.riaride.accounts.internal.application;

import com.riaride.accounts.HotelDirectory;
import com.riaride.accounts.internal.domain.AccountAdministrationPolicy;
import com.riaride.accounts.internal.domain.InvalidManagedHotelException;
import com.riaride.accounts.internal.domain.Role;
import com.riaride.accounts.internal.domain.TemporaryPasswordGenerator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The admin's account operations: list accounts, give or take away staff roles, deactivate or
 * reactivate an account (RIA-113), and create staff and hotel manager accounts (RIA-1148). The
 * rules are in AccountAdministrationPolicy; the accounts live only in the identity provider, so
 * nothing is stored here.
 */
@Service
public class ManageAccountsService {

  private static final Logger log = LoggerFactory.getLogger(ManageAccountsService.class);

  private final AccountDirectory directory;
  private final HotelDirectory hotels;
  private final TemporaryPasswordGenerator passwords;

  /** Creates the service over the identity provider's account directory. */
  public ManageAccountsService(
      AccountDirectory directory, HotelDirectory hotels, TemporaryPasswordGenerator passwords) {
    this.directory = directory;
    this.hotels = hotels;
    this.passwords = passwords;
  }

  /** Creates an account with a new temporary password, which is returned here and kept nowhere. */
  public CreatedAccount create(String actorId, NewAccountCommand command) {
    AccountAdministrationPolicy.checkNewAccount(command.role(), command.hotelId());
    requireKnownHotel(command.hotelId());
    var password = passwords.next();
    var account =
        directory.create(
            new NewStaffAccount(
                command.email().strip().toLowerCase(Locale.ROOT),
                command.firstName().strip(),
                command.lastName().strip(),
                command.role(),
                command.hotelId(),
                password));
    // Ids and the role only: who created what, with no personal data.
    log.info("Account {} created with role {} by {}", account.id(), command.role(), actorId);
    return new CreatedAccount(account, password);
  }

  private void requireKnownHotel(UUID hotelId) {
    if (hotelId != null && hotels.findAll().stream().noneMatch(h -> h.id().equals(hotelId))) {
      throw new InvalidManagedHotelException("No hotel of the group has this id");
    }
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
