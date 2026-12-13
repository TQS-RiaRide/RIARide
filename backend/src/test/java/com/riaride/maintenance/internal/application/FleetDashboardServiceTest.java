package com.riaride.maintenance.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.HubOccupancies;
import com.riaride.fleet.HubOccupancyLevel;
import com.riaride.fleet.HubOccupancyView;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): the operator's fleet dashboard (RIA-120) is the hubs' occupancy and the
// open tickets, each as the module that owns them returns it. The fleet module's HubOccupancies and
// TicketViews are the mocked boundaries.
@ExtendWith(MockitoExtension.class)
class FleetDashboardServiceTest {

  @Mock private HubOccupancies hubOccupancies;

  @Mock private TicketViews ticketViews;

  @Requirement("RIA-120")
  @Test
  void shouldCombineHubOccupancyAndOpenTickets() {
    var hubs =
        List.of(
            new HubOccupancyView(
                UUID.randomUUID(), "Marés Centro", "Marés Centro", 10, 10, HubOccupancyLevel.FULL),
            new HubOccupancyView(
                UUID.randomUUID(),
                "Salinas Miradouro",
                null,
                10,
                1,
                HubOccupancyLevel.ALMOST_EMPTY));
    var tickets = List.of(mock(TicketView.class), mock(TicketView.class));
    when(hubOccupancies.all()).thenReturn(hubs);
    when(ticketViews.openTickets()).thenReturn(tickets);

    var dashboard = new FleetDashboardService(hubOccupancies, ticketViews).read();

    assertThat(dashboard.hubs()).containsExactlyElementsOf(hubs);
    assertThat(dashboard.openTickets()).containsExactlyElementsOf(tickets);
  }
}
