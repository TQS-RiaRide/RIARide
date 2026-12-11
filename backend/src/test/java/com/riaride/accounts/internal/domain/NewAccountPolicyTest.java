package com.riaride.accounts.internal.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

// Unit test (Surefire): which accounts an admin may create (RIA-1148). Operators, technicians and
// hotel managers only, and a hotel exactly when the account is a hotel manager's.
class NewAccountPolicyTest {

  private static final UUID HOTEL = UUID.fromString("00000000-0000-0000-0000-000000000002");

  @Requirement("RIA-1148")
  @ParameterizedTest
  @EnumSource(
      value = Role.class,
      names = {"OPERATOR", "TECHNICIAN"})
  void shouldAllowStaffAccountsWithoutAHotel(Role role) {
    assertThatCode(() -> AccountAdministrationPolicy.checkNewAccount(role, null))
        .doesNotThrowAnyException();
  }

  @Requirement("RIA-1148")
  @Test
  void shouldAllowAHotelManagerWithAHotel() {
    assertThatCode(() -> AccountAdministrationPolicy.checkNewAccount(Role.HOTEL_MANAGER, HOTEL))
        .doesNotThrowAnyException();
  }

  @Requirement("RIA-1148")
  @ParameterizedTest
  @EnumSource(
      value = Role.class,
      names = {"ADMIN", "GUEST"})
  void shouldRefuseTheRolesOutsideTheAllowlist(Role role) {
    assertThatThrownBy(() -> AccountAdministrationPolicy.checkNewAccount(role, null))
        .isInstanceOf(RoleNotAssignableException.class);
  }

  @Requirement("RIA-1148")
  @Test
  void shouldRefuseAHotelManagerWithoutAHotel() {
    assertThatThrownBy(() -> AccountAdministrationPolicy.checkNewAccount(Role.HOTEL_MANAGER, null))
        .isInstanceOf(InvalidManagedHotelException.class);
  }

  @Requirement("RIA-1148")
  @ParameterizedTest
  @EnumSource(
      value = Role.class,
      names = {"OPERATOR", "TECHNICIAN"})
  void shouldRefuseAHotelForARoleThatManagesNone(Role role) {
    assertThatThrownBy(() -> AccountAdministrationPolicy.checkNewAccount(role, HOTEL))
        .isInstanceOf(InvalidManagedHotelException.class);
  }
}
