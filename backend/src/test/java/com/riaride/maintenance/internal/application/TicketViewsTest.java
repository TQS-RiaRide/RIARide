package com.riaride.maintenance.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.fleet.VehicleCondition;
import com.riaride.fleet.VehicleMaintenance;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): tickets read together with the state of their bikes (RIA-93, RIA-95,
// RIA-120). The bikes are asked of the fleet module once, whatever the number of tickets, and an
// empty list does not ask at all.
@ExtendWith(MockitoExtension.class)
class TicketViewsTest {

  private static final UUID PRAIA_BIKE = UUID.fromString("00000000-0000-0000-0000-0000000e0901");
  private static final UUID CENTRO_BIKE = UUID.fromString("00000000-0000-0000-0000-0000000e0902");
  private static final VehicleCondition PRAIA =
      new VehicleCondition(PRAIA_BIKE, "EB-901", "MAINTENANCE", true, "Marés Praia");
  private static final VehicleCondition CENTRO =
      new VehicleCondition(CENTRO_BIKE, "EB-902", "MAINTENANCE", false, "Marés Centro");

  @Mock private MaintenanceTicketRepository tickets;

  @Mock private VehicleMaintenance fleet;

  private TicketViews views;
  private MaintenanceTicket first;
  private MaintenanceTicket second;

  @BeforeEach
  void setUp() {
    views = new TicketViews(tickets, fleet);
    var now = FixedClockConfiguration.NOW;
    first = MaintenanceTicket.openByOperator(PRAIA_BIKE, "Flat tyre", now, Duration.ofHours(24));
    second = MaintenanceTicket.openByOperator(CENTRO_BIKE, "Brakes", now, Duration.ofHours(12));
  }

  @Requirement("RIA-93")
  @Test
  void shouldGiveATicketWithTheStateOfItsBike() {
    when(fleet.conditions(List.of(PRAIA_BIKE))).thenReturn(List.of(PRAIA));

    var view = views.of(first);

    assertThat(view.ticket()).isSameAs(first);
    assertThat(view.vehicle()).isEqualTo(PRAIA);
  }

  @Requirement("RIA-93")
  @Test
  void shouldGiveATechniciansOpenTicketsEachWithItsOwnBike() {
    when(tickets.findOpenByTechnicianId("tech-1")).thenReturn(List.of(second, first));
    when(fleet.conditions(List.of(CENTRO_BIKE, PRAIA_BIKE))).thenReturn(List.of(PRAIA, CENTRO));

    var result = views.openTicketsAssignedTo("tech-1");

    assertThat(result)
        .extracting(TicketView::ticket, TicketView::vehicle)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple(second, CENTRO),
            org.assertj.core.groups.Tuple.tuple(first, PRAIA));
  }

  @Requirement("RIA-120")
  @Test
  void shouldGiveEveryOpenTicketWithItsBike() {
    when(tickets.findOpen()).thenReturn(List.of(first, second));
    when(fleet.conditions(List.of(PRAIA_BIKE, CENTRO_BIKE))).thenReturn(List.of(PRAIA, CENTRO));

    var result = views.openTickets();

    assertThat(result).hasSize(2);
    assertThat(result.get(0).vehicle().code()).isEqualTo("EB-901");
    assertThat(result.get(1).vehicle().code()).isEqualTo("EB-902");
  }

  @Requirement("RIA-120")
  @Test
  void shouldAskTheFleetOnceForTwoTicketsOfTheSameBike() {
    var another =
        MaintenanceTicket.openByOperator(
            PRAIA_BIKE, "Light", FixedClockConfiguration.NOW, Duration.ofHours(24));
    when(tickets.findOpen()).thenReturn(List.of(first, another));
    when(fleet.conditions(List.of(PRAIA_BIKE))).thenReturn(List.of(PRAIA));

    assertThat(views.openTickets()).hasSize(2);
  }

  @Requirement("RIA-120")
  @Test
  void shouldNotAskTheFleetWhenNoTicketIsOpen() {
    when(tickets.findOpen()).thenReturn(List.of());

    assertThat(views.openTickets()).isEmpty();
    verify(fleet, never()).conditions(org.mockito.ArgumentMatchers.anyCollection());
  }
}
