package com.riaride.maintenance.internal.web;

import com.riaride.maintenance.internal.application.TicketViews;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// The tickets page's list of open tickets (RIA-95): GET /api/v1/tickets, earliest SLA deadline
// first, each with its out-of-SLA mark. The fleet dashboard reads GET /api/v1/fleet-dashboard,
// which reuses openTickets(). SecurityConfiguration also restricts it to operators and admins.
@RestController
class TicketListController {

  private final TicketViews ticketViews;

  TicketListController(TicketViews ticketViews) {
    this.ticketViews = ticketViews;
  }

  @GetMapping("/api/v1/tickets")
  @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN')")
  List<AssignedTicketResponse> openTickets() {
    return ticketViews.openTickets().stream().map(AssignedTicketResponse::from).toList();
  }
}
