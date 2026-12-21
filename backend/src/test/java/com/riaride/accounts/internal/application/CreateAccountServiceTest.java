package com.riaride.accounts.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.HotelDirectory;
import com.riaride.accounts.HotelSummary;
import com.riaride.accounts.internal.domain.InvalidManagedHotelException;
import com.riaride.accounts.internal.domain.Role;
import com.riaride.accounts.internal.domain.RoleNotAssignableException;
import com.riaride.accounts.internal.domain.TemporaryPasswordGenerator;
import java.security.SecureRandom;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): an admin creates an account (RIA-1148).
@ExtendWith(MockitoExtension.class)
class CreateAccountServiceTest {

  private static final String ADMIN_ID = "9a0e8b8c-3c39-4f43-8a3b-6c7b0e6a1f01";
  private static final String NEW_ID = "2f1d3c4b-5a69-4788-9a0b-1c2d3e4f5a6b";
  private static final UUID PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");

  @Mock private AccountDirectory directory;
  @Mock private HotelDirectory hotels;

  private ManageAccountsService service() {
    lenient()
        .when(directory.find(ADMIN_ID))
        .thenReturn(
            Optional.of(new Account(ADMIN_ID, "ana", "Ana Admin", null, true, Set.of(Role.ADMIN))));
    return new ManageAccountsService(
        directory, hotels, new TemporaryPasswordGenerator(new SecureRandom()));
  }

  private static Account account(Role role) {
    return new Account(NEW_ID, "lia@mares.test", "Lia Moura", "lia@mares.test", true, Set.of(role));
  }

  private NewStaffAccount sent() {
    var sent = ArgumentCaptor.forClass(NewStaffAccount.class);
    verify(directory).create(sent.capture());
    return sent.getValue();
  }

  @Requirement("RIA-1148")
  @Test
  void shouldCreateTheAccountAndReturnItsTemporaryPassword() {
    when(directory.create(any())).thenReturn(account(Role.TECHNICIAN));

    var created =
        service()
            .create(
                ADMIN_ID,
                new NewAccountCommand(
                    " Lia ", " Moura ", " Lia@Mares.test ", Role.TECHNICIAN, null));

    var sent = sent();
    assertThat(sent.firstName()).isEqualTo("Lia");
    assertThat(sent.lastName()).isEqualTo("Moura");
    assertThat(sent.email()).isEqualTo("lia@mares.test");
    assertThat(sent.role()).isEqualTo(Role.TECHNICIAN);
    assertThat(sent.hotelId()).isNull();
    assertThat(created.temporaryPassword()).hasSize(20).isEqualTo(sent.temporaryPassword());
    assertThat(created.account()).isEqualTo(account(Role.TECHNICIAN));
  }

  @Requirement("RIA-1148")
  @Test
  void shouldNeverPutThePasswordInAString() {
    when(directory.create(any())).thenReturn(account(Role.TECHNICIAN));

    var created =
        service()
            .create(
                ADMIN_ID,
                new NewAccountCommand("Lia", "Moura", "lia@mares.test", Role.TECHNICIAN, null));

    assertThat(created.toString()).doesNotContain(created.temporaryPassword());
    assertThat(sent().toString()).doesNotContain(created.temporaryPassword());
  }

  @Requirement("RIA-1148")
  @Test
  void shouldCreateAHotelManagerOfAHotelOfTheGroup() {
    when(hotels.findAll()).thenReturn(List.of(new HotelSummary(PRAIA, "Marés Praia")));
    when(directory.create(any())).thenReturn(account(Role.HOTEL_MANAGER));

    service()
        .create(
            ADMIN_ID,
            new NewAccountCommand("Lia", "Moura", "lia@mares.test", Role.HOTEL_MANAGER, PRAIA));

    assertThat(sent().hotelId()).isEqualTo(PRAIA);
  }

  @Requirement("RIA-1148")
  @Test
  void shouldRefuseAHotelThatIsNotOfTheGroup() {
    when(hotels.findAll()).thenReturn(List.of(new HotelSummary(PRAIA, "Marés Praia")));
    var command =
        new NewAccountCommand(
            "Lia", "Moura", "lia@mares.test", Role.HOTEL_MANAGER, UUID.randomUUID());

    assertThatThrownBy(() -> service().create(ADMIN_ID, command))
        .isInstanceOf(InvalidManagedHotelException.class);
    verify(directory).find(ADMIN_ID);
    verifyNoMoreInteractions(directory);
  }

  @Requirement("RIA-1148")
  @Test
  void shouldRefuseAnAdminAccountWithoutAskingTheIdentityProvider() {
    var command = new NewAccountCommand("Lia", "Moura", "lia@mares.test", Role.ADMIN, null);

    assertThatThrownBy(() -> service().create(ADMIN_ID, command))
        .isInstanceOf(RoleNotAssignableException.class);
    verify(directory).find(ADMIN_ID);
    verifyNoMoreInteractions(directory);
  }
}
