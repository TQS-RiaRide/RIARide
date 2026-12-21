package com.riaride.accounts.internal.web;

import com.riaride.accounts.internal.application.ManageAccountsService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// Account administration: an admin lists accounts, gives or takes away staff roles, deactivates or
// reactivates accounts (RIA-113), and creates staff and hotel manager accounts (RIA-1148). The
// caller is the token's subject, their Keycloak id, so
// the service can stop an admin locking themself out. A role change counts at the user's next
// login, when Keycloak issues a token with the new roles.
@RestController
@RequestMapping("/api/v1/admin/accounts")
@PreAuthorize("hasRole('ADMIN')")
class AccountAdministrationController {

  private static final int MAX_PAGE = 100;

  private final ManageAccountsService accounts;

  AccountAdministrationController(ManageAccountsService accounts) {
    this.accounts = accounts;
  }

  @GetMapping
  List<AccountResponse> list(
      JwtAuthenticationToken authentication,
      @RequestParam(defaultValue = "") String search,
      @RequestParam(defaultValue = "0") @Min(0) int first,
      @RequestParam(defaultValue = "50") @Min(1) @Max(MAX_PAGE) int max) {
    return accounts.list(authentication.getName(), search, first, max).stream()
        .map(AccountResponse::from)
        .toList();
  }

  // The only answer that holds the temporary password; Spring Security's default headers mark it
  // no-store.
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  CreatedAccountResponse create(
      @Valid @RequestBody NewAccountRequest request, JwtAuthenticationToken authentication) {
    return CreatedAccountResponse.from(
        accounts.create(authentication.getName(), request.toCommand()));
  }

  @PutMapping("/{id}/roles")
  AccountResponse changeRoles(
      @PathVariable String id,
      @Valid @RequestBody ChangeRolesRequest request,
      JwtAuthenticationToken authentication) {
    return AccountResponse.from(
        accounts.changeRoles(authentication.getName(), id, request.roles()));
  }

  @PutMapping("/{id}/status")
  AccountResponse changeStatus(
      @PathVariable String id,
      @Valid @RequestBody ChangeStatusRequest request,
      JwtAuthenticationToken authentication) {
    return AccountResponse.from(
        accounts.changeStatus(authentication.getName(), id, request.active()));
  }
}
