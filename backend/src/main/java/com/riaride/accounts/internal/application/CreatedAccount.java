package com.riaride.accounts.internal.application;

/**
 * A new account and the password its user logs in with once (RIA-1148). The password is kept
 * nowhere else, and {@code toString} hides it.
 */
public record CreatedAccount(Account account, String temporaryPassword) {

  @Override
  public String toString() {
    return "CreatedAccount[id=" + account.id() + ", temporaryPassword=********]";
  }
}
