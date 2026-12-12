package com.riaride.accounts.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): what an admin may change on an account (RIA-113). Only the staff roles
// operator, technician and admin are given or taken here; guest comes with a stay and hotel
// manager with a hotel, so they are never touched. An admin can never lock themself out.
class AccountAdministrationPolicyTest {

  private static final String ADMIN_ID = "9a0e8b8c-3c39-4f43-8a3b-6c7b0e6a1f01";
  private static final String OTHER_ID = "2f1d3c4b-5a69-4788-9a0b-1c2d3e4f5a6b";

  @Requirement("RIA-113")
  @Test
  void shouldAddTheTechnicianRoleToAUserWithoutIt() {
    var change =
        AccountAdministrationPolicy.planRoleChange(
            ADMIN_ID,
            OTHER_ID,
            EnumSet.of(Role.OPERATOR),
            EnumSet.of(Role.OPERATOR, Role.TECHNICIAN));

    assertThat(change.toAdd()).containsExactly(Role.TECHNICIAN);
    assertThat(change.toRemove()).isEmpty();
  }

  @Requirement("RIA-113")
  @Test
  void shouldRemoveTheAssignableRolesThatAreNoLongerRequested() {
    var change =
        AccountAdministrationPolicy.planRoleChange(
            ADMIN_ID,
            OTHER_ID,
            EnumSet.of(Role.OPERATOR, Role.TECHNICIAN, Role.ADMIN),
            EnumSet.of(Role.TECHNICIAN));

    assertThat(change.toAdd()).isEmpty();
    assertThat(change.toRemove()).containsExactlyInAnyOrder(Role.OPERATOR, Role.ADMIN);
  }

  @Requirement("RIA-113")
  @Test
  void shouldLeaveTheGuestAndHotelManagerRolesUntouched() {
    var change =
        AccountAdministrationPolicy.planRoleChange(
            ADMIN_ID, OTHER_ID, EnumSet.of(Role.GUEST, Role.HOTEL_MANAGER), Set.of());

    assertThat(change.toAdd()).isEmpty();
    assertThat(change.toRemove()).isEmpty();
  }

  @Requirement("RIA-113")
  @Test
  void shouldChangeNothingWhenTheRequestedRolesAreTheCurrentOnes() {
    var change =
        AccountAdministrationPolicy.planRoleChange(
            ADMIN_ID, OTHER_ID, EnumSet.of(Role.OPERATOR), EnumSet.of(Role.OPERATOR));

    assertThat(change.isEmpty()).isTrue();
  }

  @Requirement("RIA-113")
  @Test
  void shouldRejectGivingTheGuestRole() {
    assertThatThrownBy(() ->
            AccountAdministrationPolicy.planRoleChange(
                ADMIN_ID, OTHER_ID, Set.of(), EnumSet.of(Role.GUEST)))
        .isInstanceOf(RoleNotAssignableException.class)
        .hasMessageContaining("GUEST");
  }

  @Requirement("RIA-113")
  @Test
  void shouldRejectGivingTheHotelManagerRole() {
    assertThatThrownBy(() ->
            AccountAdministrationPolicy.planRoleChange(
                ADMIN_ID, OTHER_ID, Set.of(), EnumSet.of(Role.HOTEL_MANAGER)))
        .isInstanceOf(RoleNotAssignableException.class)
        .hasMessageContaining("HOTEL_MANAGER");
  }

  @Requirement("RIA-113")
  @Test
  void shouldRejectAnAdminRemovingTheirOwnAdminRole() {
    assertThatThrownBy(() ->
            AccountAdministrationPolicy.planRoleChange(
                ADMIN_ID, ADMIN_ID, EnumSet.of(Role.ADMIN), EnumSet.of(Role.OPERATOR)))
        .isInstanceOf(SelfLockoutException.class);
  }

  @Requirement("RIA-113")
  @Test
  void shouldLetAnAdminChangeTheirOtherRolesWhileKeepingAdmin() {
    var change =
        AccountAdministrationPolicy.planRoleChange(
            ADMIN_ID, ADMIN_ID, EnumSet.of(Role.ADMIN), EnumSet.of(Role.ADMIN, Role.OPERATOR));

    assertThat(change.toAdd()).containsExactly(Role.OPERATOR);
    assertThat(change.toRemove()).isEmpty();
  }

  @Requirement("RIA-113")
  @Test
  void shouldLetAnAdminRemoveTheAdminRoleOfAnotherAdmin() {
    var change =
        AccountAdministrationPolicy.planRoleChange(
            ADMIN_ID, OTHER_ID, EnumSet.of(Role.ADMIN), Set.of());

    assertThat(change.toRemove()).containsExactly(Role.ADMIN);
  }

  @Requirement("RIA-113")
  @Test
  void shouldRejectAnAdminDeactivatingTheirOwnAccount() {
    assertThatThrownBy(
            () -> AccountAdministrationPolicy.checkStatusChange(ADMIN_ID, ADMIN_ID, false))
        .isInstanceOf(SelfLockoutException.class);
  }

  @Requirement("RIA-113")
  @Test
  void shouldLetAnAdminDeactivateAnotherAccount() {
    assertThatNoException()
        .isThrownBy(() -> AccountAdministrationPolicy.checkStatusChange(ADMIN_ID, OTHER_ID, false));
  }

  @Requirement("RIA-113")
  @Test
  void shouldLetAnAdminActivateTheirOwnAccountAsANoOp() {
    assertThatNoException()
        .isThrownBy(() -> AccountAdministrationPolicy.checkStatusChange(ADMIN_ID, ADMIN_ID, true));
  }
}
