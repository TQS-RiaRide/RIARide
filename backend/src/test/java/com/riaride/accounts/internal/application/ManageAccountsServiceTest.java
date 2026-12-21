package com.riaride.accounts.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.HotelDirectory;
import com.riaride.accounts.internal.domain.GuestCannotBeStaffException;
import com.riaride.accounts.internal.domain.NotActiveAdminException;
import com.riaride.accounts.internal.domain.Role;
import com.riaride.accounts.internal.domain.RoleChange;
import com.riaride.accounts.internal.domain.SelfLockoutException;
import com.riaride.accounts.internal.domain.TemporaryPasswordGenerator;
import java.security.SecureRandom;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): the admin's account operations (RIA-113) read the account from the
// identity provider, apply the policy, and change only what differs.
@ExtendWith(MockitoExtension.class)
class ManageAccountsServiceTest {

  private static final String ADMIN_ID = "9a0e8b8c-3c39-4f43-8a3b-6c7b0e6a1f01";
  private static final String BRUNO_ID = "2f1d3c4b-5a69-4788-9a0b-1c2d3e4f5a6b";

  private static final Account BRUNO =
      new Account(
          BRUNO_ID,
          "bruno.costa",
          "Bruno Costa",
          "bruno.costa@rodaleve.test",
          true,
          EnumSet.of(Role.OPERATOR));

  private static final Account ADMIN =
      new Account(ADMIN_ID, "admin.riaride", "Ana Admin", null, true, EnumSet.of(Role.ADMIN));

  @Mock private AccountDirectory directory;

  @Mock private HotelDirectory hotels;

  private ManageAccountsService service() {
    lenient().when(directory.find(ADMIN_ID)).thenReturn(Optional.of(ADMIN));
    return new ManageAccountsService(
        directory, hotels, new TemporaryPasswordGenerator(new SecureRandom()));
  }

  @Requirement("RIA-113")
  @Test
  void shouldListTheAccountsThatMatchTheSearch() {
    when(directory.search("bruno", 0, 50)).thenReturn(List.of(BRUNO));

    assertThat(service().list(ADMIN_ID, "bruno", 0, 50)).containsExactly(BRUNO);
  }

  @Requirement("RIA-113")
  @Test
  void shouldGiveTheTechnicianRoleAndReturnTheUpdatedAccount() {
    when(directory.find(BRUNO_ID)).thenReturn(Optional.of(BRUNO));

    var updated =
        service().changeRoles(ADMIN_ID, BRUNO_ID, EnumSet.of(Role.OPERATOR, Role.TECHNICIAN));

    verify(directory).changeRoles(BRUNO_ID, new RoleChange(Set.of(Role.TECHNICIAN), Set.of()));
    assertThat(updated.roles()).containsExactlyInAnyOrder(Role.OPERATOR, Role.TECHNICIAN);
  }

  @Requirement("RIA-113")
  @Test
  void shouldKeepTheRolesThatAreNotAssignableInTheUpdatedAccount() {
    var manager = withRoles(EnumSet.of(Role.HOTEL_MANAGER));
    when(directory.find(BRUNO_ID)).thenReturn(Optional.of(manager));

    var updated = service().changeRoles(ADMIN_ID, BRUNO_ID, EnumSet.of(Role.OPERATOR));

    assertThat(updated.roles()).containsExactlyInAnyOrder(Role.HOTEL_MANAGER, Role.OPERATOR);
  }

  @Requirement("RIA-113")
  @Test
  void shouldNotCallTheIdentityProviderWhenTheRolesDoNotChange() {
    when(directory.find(BRUNO_ID)).thenReturn(Optional.of(BRUNO));

    service().changeRoles(ADMIN_ID, BRUNO_ID, EnumSet.of(Role.OPERATOR));

    verify(directory, never()).changeRoles(any(), any());
  }

  @Requirement("RIA-113")
  @Test
  void shouldRejectARoleChangeForAnUnknownAccount() {
    when(directory.find(BRUNO_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service().changeRoles(ADMIN_ID, BRUNO_ID, Set.of()))
        .isInstanceOf(AccountNotFoundException.class);
  }

  @Requirement("RIA-113")
  @Test
  void shouldNotRemoveTheAdminRoleOfTheAdminThemself() {
    var admin =
        new Account(ADMIN_ID, "admin.riaride", "Ana Admin", null, true, EnumSet.of(Role.ADMIN));
    when(directory.find(ADMIN_ID)).thenReturn(Optional.of(admin));

    assertThatThrownBy(() -> service().changeRoles(ADMIN_ID, ADMIN_ID, Set.of()))
        .isInstanceOf(SelfLockoutException.class);
    verify(directory, never()).changeRoles(any(), any());
  }

  @Requirement("RIA-113")
  @Test
  void shouldDeactivateAnAccount() {
    when(directory.find(BRUNO_ID)).thenReturn(Optional.of(BRUNO));

    var updated = service().changeStatus(ADMIN_ID, BRUNO_ID, false);

    verify(directory).setActive(BRUNO_ID, false);
    assertThat(updated.active()).isFalse();
  }

  @Requirement("RIA-113")
  @Test
  void shouldReactivateAnAccount() {
    when(directory.find(BRUNO_ID)).thenReturn(Optional.of(withActive(false)));

    var updated = service().changeStatus(ADMIN_ID, BRUNO_ID, true);

    verify(directory).setActive(BRUNO_ID, true);
    assertThat(updated.active()).isTrue();
  }

  @Requirement("RIA-113")
  @Test
  void shouldNotDeactivateTheAdminThemself() {
    assertThatThrownBy(() -> service().changeStatus(ADMIN_ID, ADMIN_ID, false))
        .isInstanceOf(SelfLockoutException.class);
    verify(directory, never()).setActive(any(), anyBoolean());
  }

  @Requirement("RIA-113")
  @Test
  void shouldRejectAStatusChangeForAnUnknownAccount() {
    when(directory.find(BRUNO_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service().changeStatus(ADMIN_ID, BRUNO_ID, false))
        .isInstanceOf(AccountNotFoundException.class);
    verify(directory, never()).setActive(any(), anyBoolean());
  }

  // RIA-4181: the token may be older than a demotion or deactivation, so the identity provider's
  // current state of the caller decides.
  @Requirement("RIA-4181")
  @Test
  void shouldRefuseEveryOperationOfACallerWhoIsNoLongerAnAdmin() {
    var demoted = new Account(ADMIN_ID, "ana", "Ana", null, true, EnumSet.of(Role.OPERATOR));
    var service = service();
    when(directory.find(ADMIN_ID)).thenReturn(Optional.of(demoted));

    assertThatThrownBy(() -> service.list(ADMIN_ID, "", 0, 50))
        .isInstanceOf(NotActiveAdminException.class);
    assertThatThrownBy(() -> service.changeRoles(ADMIN_ID, BRUNO_ID, Set.of(Role.ADMIN)))
        .isInstanceOf(NotActiveAdminException.class);
    assertThatThrownBy(() -> service.changeStatus(ADMIN_ID, BRUNO_ID, false))
        .isInstanceOf(NotActiveAdminException.class);
    verify(directory, never()).changeRoles(any(), any());
    verify(directory, never()).setActive(any(), anyBoolean());
  }

  @Requirement("RIA-4181")
  @Test
  void shouldRefuseACallerWhoIsDeactivatedOrUnknown() {
    var disabled = new Account(ADMIN_ID, "ana", "Ana", null, false, EnumSet.of(Role.ADMIN));
    var service = service();
    when(directory.find(ADMIN_ID)).thenReturn(Optional.of(disabled));

    assertThatThrownBy(() -> service.changeStatus(ADMIN_ID, BRUNO_ID, true))
        .isInstanceOf(NotActiveAdminException.class);

    when(directory.find(ADMIN_ID)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.list(ADMIN_ID, "", 0, 50))
        .isInstanceOf(NotActiveAdminException.class);
  }

  @Requirement("RIA-4183")
  @Test
  void shouldNotGiveAStaffRoleToAGuestAccount() {
    var guest = withRoles(EnumSet.of(Role.GUEST));
    when(directory.find(BRUNO_ID)).thenReturn(Optional.of(guest));

    assertThatThrownBy(() -> service().changeRoles(ADMIN_ID, BRUNO_ID, EnumSet.of(Role.OPERATOR)))
        .isInstanceOf(GuestCannotBeStaffException.class);
    verify(directory, never()).changeRoles(any(), any());
  }

  @Requirement("RIA-4183")
  @Test
  void shouldStillTakeAStaffRoleAwayFromAGuestAccount() {
    var guest = withRoles(EnumSet.of(Role.GUEST, Role.OPERATOR));
    when(directory.find(BRUNO_ID)).thenReturn(Optional.of(guest));

    var updated = service().changeRoles(ADMIN_ID, BRUNO_ID, Set.of());

    assertThat(updated.roles()).containsExactly(Role.GUEST);
  }

  private static Account withRoles(Set<Role> roles) {
    return new Account(BRUNO.id(), BRUNO.username(), BRUNO.name(), BRUNO.email(), true, roles);
  }

  private static Account withActive(boolean active) {
    return new Account(
        BRUNO.id(), BRUNO.username(), BRUNO.name(), BRUNO.email(), active, BRUNO.roles());
  }
}
