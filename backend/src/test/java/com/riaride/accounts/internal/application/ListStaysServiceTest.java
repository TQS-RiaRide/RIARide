package com.riaride.accounts.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.internal.domain.Stay;
import com.riaride.accounts.internal.domain.StayCode;
import com.riaride.accounts.internal.persistence.StayRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): the backoffice lists the stays that have not ended (RIA-1106), so a stay
// registered on another device shows too. A manager sees their hotel's, an admin every hotel's.
@ExtendWith(MockitoExtension.class)
class ListStaysServiceTest {

  private static final UUID MARES_PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final ZoneId VILA_RIA = ZoneId.of("Europe/Lisbon");
  private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
  private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), VILA_RIA);

  @Mock private StayRepository stays;

  private static Stay stayAt(UUID hotelId) {
    return Stay.register(
        hotelId,
        "Rita Almeida",
        new StayCode("K7M3Q9TX"),
        LocalDate.of(2026, 11, 28),
        LocalDate.of(2026, 12, 2),
        LocalDate.of(2026, 11, 28));
  }

  @Requirement("RIA-50")
  @Test
  void shouldListTheStaysOfTheManagersHotelThatHaveNotEnded() {
    var stay = stayAt(MARES_PRAIA);
    when(stays.findCurrentAtHotel(MARES_PRAIA, TODAY)).thenReturn(List.of(stay));

    var listed = new ListStaysService(stays, CLOCK).current(StayRegistrar.managerOf(MARES_PRAIA));

    assertThat(listed).containsExactly(stay);
  }

  @Requirement("RIA-50")
  @Test
  void shouldListTheStaysOfEveryHotelThatHaveNotEndedForAnAdmin() {
    var stay = stayAt(MARES_PRAIA);
    when(stays.findCurrent(TODAY)).thenReturn(List.of(stay));

    var listed = new ListStaysService(stays, CLOCK).current(StayRegistrar.admin());

    assertThat(listed).containsExactly(stay);
  }

  // As for the KPIs and hub capacity: a manager whose token has no hotel sees no hotel.
  @Requirement("RIA-50")
  @Test
  void shouldListNoStayForAManagerWithNoHotel() {
    var listed = new ListStaysService(stays, CLOCK).current(StayRegistrar.managerOf(null));

    assertThat(listed).isEmpty();
    verifyNoInteractions(stays);
  }

  // 23:30 UTC on 30 June is already 1 July in Vila Ria (UTC+1 in summer): a stay that checked out
  // on 30 June has ended.
  @Requirement("RIA-50")
  @Test
  void shouldTakeTodayFromTheDateInVilaRia() {
    var lateEvening = Clock.fixed(Instant.parse("2026-06-30T23:30:00Z"), VILA_RIA);
    when(stays.findCurrentAtHotel(MARES_PRAIA, LocalDate.of(2026, 7, 1))).thenReturn(List.of());

    var listed =
        new ListStaysService(stays, lateEvening).current(StayRegistrar.managerOf(MARES_PRAIA));

    assertThat(listed).isEmpty();
  }
}
