package com.riaride.maintenance.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.fleet.FaultHandling;
import com.riaride.fleet.FaultyVehicle;
import com.riaride.fleet.VehicleMaintenance;
import com.riaride.fleet.VehicleNotFoundException;
import com.riaride.fleet.VehicleRetiredException;
import com.riaride.maintenance.MaintenanceTicketOpened;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.TicketSource;
import com.riaride.maintenance.internal.domain.TicketStatus;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

// Unit test (Surefire): a fault reported by a bike opens one ticket per fault message id (RIA-97).
// A repeated message, a fault the bike already has an open ticket for, an unknown bike and a
// retired bike open nothing and raise no error.
@ExtendWith(MockitoExtension.class)
class FaultTicketServiceTest {

  private static final Instant NOW = FixedClockConfiguration.NOW;
  private static final Duration SLA = Duration.ofHours(24);
  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0901");
  private static final UUID MESSAGE = UUID.fromString("00000000-0000-0000-0000-00000000fa01");

  @Mock private VehicleMaintenance fleet;

  @Mock private MaintenanceTicketRepository tickets;

  @Mock private ApplicationEventPublisher events;

  private FaultTicketService service;

  @BeforeEach
  void setUp() {
    service = serviceAt(NOW);
  }

  private FaultTicketService serviceAt(Instant now) {
    return new FaultTicketService(
        fleet,
        tickets,
        new TicketOpener(
            tickets, events, new MaintenanceProperties(SLA), Clock.fixed(now, ZoneOffset.UTC)));
  }

  private void givenFaultHandled(FaultHandling handling) {
    when(fleet.reportFault("EB-901")).thenReturn(new FaultyVehicle(VEHICLE, "EB-901", handling));
    when(tickets.save(any(MaintenanceTicket.class))).thenAnswer(call -> call.getArgument(0));
  }

  @Requirement("RIA-97")
  @Test
  void shouldOpenTicketAndTakeAvailableBikeOutOfService() {
    givenFaultHandled(FaultHandling.OUT_OF_SERVICE);

    var opened = service.openForFault("EB-901", MESSAGE, "BRAKES", "Brake pressure low").get();

    var ticket = opened.ticket();
    assertThat(ticket.getVehicleId()).isEqualTo(VEHICLE);
    assertThat(ticket.getSource()).isEqualTo(TicketSource.TELEMETRY);
    assertThat(ticket.getFaultMessageId()).isEqualTo(MESSAGE);
    assertThat(ticket.getOpenedAt()).isEqualTo(NOW);
    assertThat(ticket.getSlaDueAt()).isEqualTo(NOW.plus(SLA));
    assertThat(opened.vehicleCode()).isEqualTo("EB-901");
    assertThat(opened.handling()).isEqualTo(FaultHandling.OUT_OF_SERVICE);
    verify(tickets).save(ticket);
    var event = ArgumentCaptor.forClass(MaintenanceTicketOpened.class);
    verify(events).publishEvent(event.capture());
    assertThat(event.getValue())
        .isEqualTo(new MaintenanceTicketOpened(ticket.getId(), VEHICLE, NOW));
  }

  @Requirement("RIA-97")
  @Test
  void shouldOpenTicketAtOnceForBikeInUse() {
    givenFaultHandled(FaultHandling.PENDING_UNTIL_TRIP_ENDS);

    var opened = service.openForFault("EB-901", MESSAGE, "LOCK", "Lock stuck").get();

    assertThat(opened.handling()).isEqualTo(FaultHandling.PENDING_UNTIL_TRIP_ENDS);
    verify(tickets).save(opened.ticket());
    verify(events).publishEvent(any(MaintenanceTicketOpened.class));
  }

  @Requirement("RIA-97")
  @Test
  void shouldOpenTicketForBikeAlreadyInMaintenance() {
    givenFaultHandled(FaultHandling.ALREADY_OUT_OF_SERVICE);

    var opened = service.openForFault("EB-901", MESSAGE, "LIGHTS", "Light broken").get();

    assertThat(opened.handling()).isEqualTo(FaultHandling.ALREADY_OUT_OF_SERVICE);
    verify(tickets).save(opened.ticket());
  }

  @Requirement("RIA-97")
  @Test
  void shouldIgnoreRepeatedMessageId() {
    when(tickets.existsByFaultMessageId(MESSAGE)).thenReturn(true);

    var opened = service.openForFault("EB-901", MESSAGE, "BRAKES", "Brake pressure low");

    assertThat(opened).isEmpty();
    verifyNoInteractions(fleet, events);
    verify(tickets, never()).save(any());
  }

  @Requirement("RIA-97")
  @Test
  void shouldIgnoreFaultForUnknownBike() {
    when(fleet.reportFault("EB-901")).thenThrow(VehicleNotFoundException.withCode());

    var opened = service.openForFault("EB-901", MESSAGE, "BRAKES", "Brake pressure low");

    assertThat(opened).isEmpty();
    verify(tickets, never()).save(any());
    verifyNoInteractions(events);
  }

  @Requirement("RIA-97")
  @Test
  void shouldIgnoreFaultForRetiredBike() {
    when(fleet.reportFault("EB-901")).thenThrow(new VehicleRetiredException());

    var opened = service.openForFault("EB-901", MESSAGE, "BRAKES", "Brake pressure low");

    assertThat(opened).isEmpty();
    verify(tickets, never()).save(any());
    verifyNoInteractions(events);
  }

  @Requirement("RIA-97")
  @Test
  void shouldStoreOpeningTimeTruncatedToMicros() {
    service = serviceAt(NOW.plusNanos(123_456_789));
    givenFaultHandled(FaultHandling.OUT_OF_SERVICE);

    var opened = service.openForFault("EB-901", MESSAGE, "BRAKES", "Brake pressure low").get();

    var micros = NOW.plusNanos(123_456_000);
    assertThat(opened.ticket().getOpenedAt()).isEqualTo(micros);
    assertThat(opened.ticket().getSlaDueAt()).isEqualTo(micros.plus(SLA));
  }

  @Requirement("RIA-97")
  @Test
  void shouldNotOpenSecondTicketWhenAnotherInstanceStoredItWhileWaitingForTheLock() {
    when(tickets.existsByFaultMessageId(MESSAGE)).thenReturn(false, true);
    when(fleet.reportFault("EB-901"))
        .thenReturn(new FaultyVehicle(VEHICLE, "EB-901", FaultHandling.ALREADY_OUT_OF_SERVICE));

    var opened = service.openForFault("EB-901", MESSAGE, "BRAKES", "Brake pressure low");

    assertThat(opened).isEmpty();
    verify(fleet).reportFault("EB-901");
    verify(tickets, never()).save(any());
    verifyNoInteractions(events);
  }

  @Requirement("RIA-97")
  @Test
  void shouldStoreTheFaultCodeOnTheTicket() {
    givenFaultHandled(FaultHandling.OUT_OF_SERVICE);

    var opened = service.openForFault("EB-901", MESSAGE, "BRAKES", "Brake pressure low").get();

    assertThat(opened.ticket().getFaultCode()).isEqualTo("BRAKES");
  }

  // The simulator raises random faults, so a bike in maintenance would gather a ticket for every
  // repeat of the same fault. A new message with a fault code the bike already has an open ticket
  // for opens nothing.
  @Requirement("RIA-97")
  @Test
  void shouldNotOpenSecondTicketForFaultCodeTheBikeHasAnOpenTicketFor() {
    when(fleet.reportFault("EB-901"))
        .thenReturn(new FaultyVehicle(VEHICLE, "EB-901", FaultHandling.ALREADY_OUT_OF_SERVICE));
    when(tickets.existsByVehicleIdAndFaultCodeAndStatus(VEHICLE, "BRAKES", TicketStatus.OPEN))
        .thenReturn(true);

    var opened = service.openForFault("EB-901", MESSAGE, "BRAKES", "Brake pressure low");

    assertThat(opened).isEmpty();
    verify(tickets, never()).save(any());
    verifyNoInteractions(events);
  }

  @Requirement("RIA-97")
  @Test
  void shouldOpenTicketForAnotherFaultCodeOfABikeWithAnOpenTicket() {
    givenFaultHandled(FaultHandling.ALREADY_OUT_OF_SERVICE);
    when(tickets.existsByVehicleIdAndFaultCodeAndStatus(VEHICLE, "LIGHTS", TicketStatus.OPEN))
        .thenReturn(false);

    var opened = service.openForFault("EB-901", MESSAGE, "LIGHTS", "Light broken");

    assertThat(opened).isPresent();
    verify(tickets).save(opened.get().ticket());
  }
}
