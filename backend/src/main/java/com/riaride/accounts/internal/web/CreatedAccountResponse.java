package com.riaride.accounts.internal.web;

import com.riaride.accounts.internal.application.CreatedAccount;

// A new account and its temporary password (RIA-1148), answered once. toString hides the password,
// so debug logging of the response does too.
record CreatedAccountResponse(AccountResponse account, String temporaryPassword) {

  static CreatedAccountResponse from(CreatedAccount created) {
    return new CreatedAccountResponse(
        AccountResponse.from(created.account()), created.temporaryPassword());
  }

  @Override
  public String toString() {
    return "CreatedAccountResponse[id=" + account.id() + ", temporaryPassword=********]";
  }
}
