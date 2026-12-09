package com.riaride.accounts.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.internal.application.AccountNotFoundException;
import com.riaride.accounts.internal.application.IdentityProviderUnavailableException;
import com.riaride.accounts.internal.domain.Role;
import com.riaride.accounts.internal.domain.RoleNotAssignableException;
import com.riaride.accounts.internal.domain.SelfLockoutException;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): account administration errors (RIA-113) become problem details, and an
// unavailable identity provider never shows the Keycloak answer.
class AccountAdministrationProblemHandlerTest {

  private final AccountAdministrationProblemHandler handler =
      new AccountAdministrationProblemHandler();

  @Requirement("RIA-113")
  @Test
  void shouldAnswer404ForAnUnknownAccount() {
    var problem = handler.notFound(new AccountNotFoundException());

    assertThat(problem.getStatus()).isEqualTo(404);
    assertThat(problem.getTitle()).isEqualTo("Account not found");
  }

  @Requirement("RIA-113")
  @Test
  void shouldAnswer400ForARoleThatIsNotAssignable() {
    var problem = handler.notAssignable(new RoleNotAssignableException(Role.GUEST));

    assertThat(problem.getStatus()).isEqualTo(400);
    assertThat(problem.getTitle()).isEqualTo("Role not assignable");
    assertThat(problem.getDetail()).contains("GUEST");
  }

  @Requirement("RIA-113")
  @Test
  void shouldAnswer409ForASelfLockout() {
    var problem =
        handler.selfLockout(
            new SelfLockoutException("An admin cannot remove their own admin role"));

    assertThat(problem.getStatus()).isEqualTo(409);
    assertThat(problem.getTitle()).isEqualTo("Admin self-lockout");
  }

  @Requirement("RIA-113")
  @Test
  void shouldAnswer503WithAGenericDetail() {
    var problem =
        handler.unavailable(
            new IdentityProviderUnavailableException(
                "The Keycloak Admin API answered HTTP 403", null));

    assertThat(problem.getStatus()).isEqualTo(503);
    assertThat(problem.getDetail()).doesNotContain("Keycloak", "403");
  }
}
