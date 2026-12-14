package com.riaride.accounts.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.StayCancelled;
import com.riaride.accounts.StayShortened;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

// Unit test (Surefire): who may change a stay, and what the other modules are told (RIA-1147).
@ExtendWith(MockitoExtension.class)
class ChangeStayServiceTest {

  private static final UUID HOTEL = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID OTHER_HOTEL = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneId.of("Europe/Lisbon"));

  @Mock private StayRepository stays;
  @Mock private GuestRepository guests;
  @Mock private ApplicationEventPublisher events;

  private ChangeStayService service;

  @BeforeEach
  void setUp() {
    service = new ChangeStayService(stays, guests, events, CLOCK);
  }

  private Stay stored(LocalDate checkIn, LocalDate checkOut) {
    var stay =
        Stay.register(HOTEL, "Rita Almeida", new StayCode("K7M3Q9TX"), checkIn, checkOut, checkIn);
    when(stays.findByIdForUpdate(stay.getId())).thenReturn(Optional.of(stay));
    return stay;
  }

  private Guest signedUp(Stay stay) {
    var guest = Guest.signUp("keycloak-id", stay.getId(), "rita@example.test", "pt");
    when(guests.findByStayId(stay.getId())).thenReturn(Optional.of(guest));
    return guest;
  }

  @Requirement("RIA-1147")
  @Test
  void shouldTellTheOtherModulesTheNewCheckOutOfASignedUpGuest() {
    var stay = stored(TODAY.minusDays(2), TODAY.plusDays(2));
    var guest = signedUp(stay);

    var changed = service.checkOut(stay.getId(), StayRegistrar.managerOf(HOTEL));

    assertThat(changed.getCheckOut()).isEqualTo(TODAY);
    verify(events).publishEvent(new StayShortened(guest.getId(), TODAY));
  }

  @Requirement("RIA-1147")
  @Test
  void shouldTellNobodyWhenNoGuestHasSignedUp() {
    var stay = stored(TODAY.minusDays(2), TODAY.plusDays(2));

    service.checkOut(stay.getId(), StayRegistrar.admin());

    verifyNoInteractions(events);
  }

  @Requirement("RIA-1147")
  @Test
  void shouldTellTheOtherModulesThatASignedUpGuestsStayIsCancelled() {
    var stay = stored(TODAY.plusDays(5), TODAY.plusDays(8));
    var guest = signedUp(stay);

    service.cancel(stay.getId(), StayRegistrar.managerOf(HOTEL));

    verify(events).publishEvent(new StayCancelled(guest.getId()));
  }

  @Requirement("RIA-1147")
  @Test
  void shouldRefuseAManagerOfAnotherHotel() {
    var stay = stored(TODAY.minusDays(2), TODAY.plusDays(2));
    var other = StayRegistrar.managerOf(OTHER_HOTEL);

    assertThatThrownBy(() -> service.checkOut(stay.getId(), other))
        .isInstanceOf(HotelAccessDeniedException.class);
    assertThatThrownBy(() -> service.cancel(stay.getId(), other))
        .isInstanceOf(HotelAccessDeniedException.class);
    assertThat(stay.getCheckOut()).isEqualTo(TODAY.plusDays(2));
    verifyNoInteractions(events);
  }

  @Requirement("RIA-1147")
  @Test
  void shouldRefuseAnUnknownStay() {
    var unknown = UUID.randomUUID();
    when(stays.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.cancel(unknown, StayRegistrar.admin()))
        .isInstanceOf(StayNotFoundException.class);
  }
}
