package com.riaride.maintenance.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.fleet.FaultHandling;
import com.riaride.fleet.FaultyVehicle;
import com.riaride.fleet.VehicleMaintenance;
import com.riaride.maintenance.MaintenanceTicketOpened;
import com.riaride.maintenance.internal.domain.InvalidTicketException;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.TicketSource;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

// Unit test (Surefire): the public port the trips module uses when a guest reports a problem with
// the bike they ride (RIA-133). It opens the same ticket as an operator does, with the source
// GUEST, and the bike leaves service through the fleet API (or is flagged until its trip ends).
@ExtendWith(MockitoExtension.class)
class OpenTicketByGuestTest {

  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0901");

  @Mock private VehicleMaintenance fleet;

  @Mock private MaintenanceTicketRepository tickets;

  @Mock private ApplicationEventPublisher events;

  private OpenTicketService service;

  @BeforeEach
  void setUp() {
    service =
        new OpenTicketService(
            fleet,
            new TicketOpener(
                tickets,
                events,
                new MaintenanceProperties(Duration.ofHours(24)),
                Clock.fixed(FixedClockConfiguration.NOW, ZoneOffset.UTC)));
  }

  @Requirement("RIA-3830")
  @Test
  void shouldOpenATicketFromTheGuestAndTakeTheBikeOutOfService() {
    when(fleet.reportFault("EB-901"))
        .thenReturn(new FaultyVehicle(VEHICLE, "EB-901", FaultHandling.OUT_OF_SERVICE));
    when(tickets.save(any(MaintenanceTicket.class))).thenAnswer(call -> call.getArgument(0));

    var ticketId = service.reportByGuest("EB-901", "The chain keeps slipping");

    var saved = ArgumentCaptor.forClass(MaintenanceTicket.class);
    verify(tickets).save(saved.capture());
    assertThat(saved.getValue().getId()).isEqualTo(ticketId);
    assertThat(saved.getValue().getSource()).isEqualTo(TicketSource.GUEST);
    assertThat(saved.getValue().getVehicleId()).isEqualTo(VEHICLE);
    verify(events).publishEvent(any(MaintenanceTicketOpened.class));
  }

  @Requirement("RIA-3830")
  @Test
  void shouldChangeNothingWhenTheDescriptionIsEmpty() {
    assertThatThrownBy(() -> service.reportByGuest("EB-901", " "))
        .isInstanceOf(InvalidTicketException.class);

    verifyNoInteractions(fleet, tickets, events);
  }
}
