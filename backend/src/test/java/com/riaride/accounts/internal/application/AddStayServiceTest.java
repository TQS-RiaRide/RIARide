package com.riaride.accounts.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.StayNotStartedException;
import com.riaride.accounts.internal.domain.CurrentStayNotEndedException;
import com.riaride.accounts.internal.domain.Guest;
import com.riaride.accounts.internal.domain.Stay;
import com.riaride.accounts.internal.domain.StayAlreadyEndedException;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): a returning guest adds a new stay only after their current one has ended,
// and only with the unused code of an active stay (BR1).
@ExtendWith(MockitoExtension.class)
class AddStayServiceTest {

  private static final ZoneId VILA_RIA = ZoneId.of("Europe/Lisbon");
  private static final UUID MARES_CENTRO = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID MARES_PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final StayCode OLD_CODE = new StayCode("P4R8W2NZ");
  private static final StayCode NEW_CODE = new StayCode("K7M3Q9TX");
  private static final String KEYCLOAK_ID = "8d1f7c52-3c1e-4a8e-9b0e-2f4f6d7a9c11";

  @Mock private StayRepository stays;

  @Mock private GuestRepository guests;

  private final Stay earlier =
      stay(MARES_CENTRO, OLD_CODE, LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 14));

  private final Stay next =
      stay(MARES_PRAIA, NEW_CODE, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5));

  private final Guest guest =
      Guest.signUp(KEYCLOAK_ID, earlier.getId(), "rita.almeida@example.test", "pt");

  private static Stay stay(UUID hotel, StayCode code, LocalDate checkIn, LocalDate checkOut) {
    return Stay.register(hotel, "Rita Almeida", code, checkIn, checkOut, checkIn);
  }

  // Vila Ria is on UTC in November and December, so these instants are also local times.
  private AddStayService serviceAt(String instant) {
    return new AddStayService(stays, guests, Clock.fixed(Instant.parse(instant), VILA_RIA));
  }

  private AddStayService service() {
    return serviceAt("2026-12-02T10:00:00Z");
  }

  private void givenTheGuestAndTheirStay() {
    when(guests.findByKeycloakId(KEYCLOAK_ID)).thenReturn(Optional.of(guest));
    when(stays.findById(earlier.getId())).thenReturn(Optional.of(earlier));
  }

  @Requirement("RIA-1142")
  @Test
  void shouldLinkTheAccountToTheNewStay() {
    givenTheGuestAndTheirStay();
    when(stays.findByStayCode(NEW_CODE)).thenReturn(Optional.of(next));

    var added = service().addStay(KEYCLOAK_ID, " k7m3q9tx ");

    assertThat(added.checkIn()).isEqualTo(next.getCheckIn());
    assertThat(added.checkOut()).isEqualTo(next.getCheckOut());
    assertThat(added.ended()).isFalse();
    assertThat(guest.getStayId()).isEqualTo(next.getId());
    verify(guests).saveAndFlush(guest);
  }

  @Requirement("RIA-1142")
  @Test
  void shouldAcceptTheNewStayOnItsCheckInDay() {
    givenTheGuestAndTheirStay();
    when(stays.findByStayCode(NEW_CODE)).thenReturn(Optional.of(next));

    serviceAt("2026-12-01T00:00:00Z").addStay(KEYCLOAK_ID, NEW_CODE.value());

    assertThat(guest.getStayId()).isEqualTo(next.getId());
  }

  // The code is not even looked up, so a guest whose stay has not ended cannot probe codes.
  @Requirement("RIA-1142")
  @Test
  void shouldRefuseOnTheCheckOutDayOfTheCurrentStayWithoutLookingAtTheCode() {
    givenTheGuestAndTheirStay();

    assertThatThrownBy(
            () -> serviceAt("2026-11-14T23:59:00Z").addStay(KEYCLOAK_ID, NEW_CODE.value()))
        .isInstanceOf(CurrentStayNotEndedException.class);

    verify(stays, never()).findByStayCode(any());
    verify(guests, never()).saveAndFlush(any());
  }

  @Requirement("RIA-1142")
  @ParameterizedTest
  @ValueSource(strings = {"ZZZZ2222", "short", "OOOO0000"})
  void shouldRefuseAnUnknownOrMalformedCode(String code) {
    givenTheGuestAndTheirStay();

    assertThatThrownBy(() -> service().addStay(KEYCLOAK_ID, code))
        .isInstanceOf(InvalidStayCodeException.class);

    assertThat(guest.getStayId()).isEqualTo(earlier.getId());
  }

  @Requirement("RIA-1142")
  @Test
  void shouldRefuseACodeAnotherAccountUses() {
    givenTheGuestAndTheirStay();
    when(stays.findByStayCode(NEW_CODE)).thenReturn(Optional.of(next));
    when(guests.existsByStayId(next.getId())).thenReturn(true);

    assertThatThrownBy(() -> service().addStay(KEYCLOAK_ID, NEW_CODE.value()))
        .isInstanceOf(InvalidStayCodeException.class);

    verify(guests, never()).saveAndFlush(any());
  }

  @Requirement("RIA-1142")
  @Test
  void shouldRefuseAStayThatHasEnded() {
    givenTheGuestAndTheirStay();
    when(stays.findByStayCode(NEW_CODE)).thenReturn(Optional.of(next));

    assertThatThrownBy(
            () -> serviceAt("2026-12-06T00:00:00Z").addStay(KEYCLOAK_ID, NEW_CODE.value()))
        .isInstanceOf(StayAlreadyEndedException.class);
  }

  @Requirement("RIA-1142")
  @Test
  void shouldRefuseAStayBeforeItsCheckInDay() {
    givenTheGuestAndTheirStay();
    when(stays.findByStayCode(NEW_CODE)).thenReturn(Optional.of(next));

    assertThatThrownBy(
            () -> serviceAt("2026-11-30T23:59:00Z").addStay(KEYCLOAK_ID, NEW_CODE.value()))
        .isInstanceOf(StayNotStartedException.class);
  }

  @Requirement("RIA-1142")
  @Test
  void shouldRefuseAUserWithoutAGuestAccount() {
    assertThatThrownBy(() -> service().addStay(KEYCLOAK_ID, NEW_CODE.value()))
        .isInstanceOf(GuestAccountNotFoundException.class);
    assertThatThrownBy(() -> service().currentStay(KEYCLOAK_ID))
        .isInstanceOf(GuestAccountNotFoundException.class);

    verifyNoInteractions(stays);
  }

  @Requirement("RIA-1142")
  @Test
  void shouldSayTheCurrentStayHasNotEndedOnItsCheckOutDay() {
    givenTheGuestAndTheirStay();

    assertThat(serviceAt("2026-11-14T23:59:00Z").currentStay(KEYCLOAK_ID).ended()).isFalse();
  }

  @Requirement("RIA-1142")
  @Test
  void shouldSayTheCurrentStayHasEndedTheDayAfterCheckOut() {
    givenTheGuestAndTheirStay();

    var current = serviceAt("2026-11-15T00:00:00Z").currentStay(KEYCLOAK_ID);

    assertThat(current)
        .isEqualTo(new CurrentStay(earlier.getCheckIn(), earlier.getCheckOut(), true));
  }
}
