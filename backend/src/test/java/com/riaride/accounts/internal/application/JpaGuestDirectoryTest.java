package com.riaride.accounts.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.StayNotStartedException;
import com.riaride.accounts.internal.domain.Guest;
import com.riaride.accounts.internal.domain.Stay;
import com.riaride.accounts.internal.domain.StayCode;
import com.riaride.accounts.internal.persistence.GuestRepository;
import com.riaride.accounts.internal.persistence.StayRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): the guest other modules act for has an active stay today in Vila Ria
// (BR1), from the check-in day to the check-out day (RIA-1141).
@ExtendWith(MockitoExtension.class)
class JpaGuestDirectoryTest {

  private static final ZoneId VILA_RIA = ZoneId.of("Europe/Lisbon");
  private static final UUID MARES_CENTRO = UUID.fromString("00000000-0000-0000-0000-000000000001");
  // Summer time in Vila Ria (UTC+1), so the day there starts before the day in UTC.
  private static final LocalDate CHECK_IN = LocalDate.of(2027, 7, 10);
  private static final LocalDate CHECK_OUT = LocalDate.of(2027, 7, 14);
  private static final String KEYCLOAK_ID = "8d1f7c52-3c1e-4a8e-9b0e-2f4f6d7a9c11";

  @Mock private GuestRepository guests;

  @Mock private StayRepository stays;

  private final Stay stay =
      Stay.register(
          MARES_CENTRO,
          "Rita Almeida",
          new StayCode("K7M3Q9TX"),
          CHECK_IN,
          CHECK_OUT,
          CHECK_IN.minusDays(30));

  private final Guest guest =
      Guest.signUp(KEYCLOAK_ID, stay.getId(), "rita.almeida@example.test", "pt");

  private JpaGuestDirectory directoryAt(String instant) {
    when(guests.findByKeycloakId(KEYCLOAK_ID)).thenReturn(Optional.of(guest));
    when(stays.findById(stay.getId())).thenReturn(Optional.of(stay));
    return new JpaGuestDirectory(guests, stays, Clock.fixed(Instant.parse(instant), VILA_RIA));
  }

  @Requirement("RIA-52")
  @Test
  void shouldRefuseTheGuestUntilMidnightOfTheCheckInDayAndNameTheCheckInDate() {
    var directory = directoryAt("2027-07-09T22:59:59Z");

    assertThatThrownBy(() -> directory.findActiveGuest(KEYCLOAK_ID))
        .isInstanceOfSatisfying(
            StayNotStartedException.class,
            refusal -> assertThat(refusal.checkIn()).isEqualTo(CHECK_IN));
  }

  @Requirement("RIA-52")
  @Test
  void shouldFindTheGuestFromMidnightOfTheCheckInDayInVilaRia() {
    var found = directoryAt("2027-07-09T23:00:00Z").findActiveGuest(KEYCLOAK_ID);

    assertThat(found)
        .hasValueSatisfying(active -> {
          assertThat(active.guestId()).isEqualTo(guest.getId());
          assertThat(active.checkOut()).isEqualTo(CHECK_OUT);
        });
  }

  @Requirement("RIA-52")
  @Test
  void shouldFindTheGuestOnTheDayAfterCheckIn() {
    var found = directoryAt("2027-07-11T09:00:00Z").findActiveGuest(KEYCLOAK_ID);

    assertThat(found).isPresent();
  }
}
