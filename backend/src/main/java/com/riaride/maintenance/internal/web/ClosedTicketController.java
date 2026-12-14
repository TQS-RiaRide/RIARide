package com.riaride.maintenance.internal.web;

import com.riaride.maintenance.internal.application.TicketViews;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// The closed tickets with their close time and resolution note, the last one closed first
// (RIA-1145), split by role as the lists of open tickets are: operators and admins read every one,
// a technician only their own, taken from the token's subject. SecurityConfiguration also restricts
// each path.
@RestController
class ClosedTicketController {

  private final TicketViews ticketViews;

  ClosedTicketController(TicketViews ticketViews) {
    this.ticketViews = ticketViews;
  }

  @GetMapping("/api/v1/tickets/closed")
  @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN')")
  List<AssignedTicketResponse> closedTickets() {
    return ticketViews.closedTickets().stream().map(AssignedTicketResponse::from).toList();
  }

  @GetMapping("/api/v1/tickets/assigned-to-me/closed")
  @PreAuthorize("hasRole('TECHNICIAN')")
  List<AssignedTicketResponse> myClosedTickets(@AuthenticationPrincipal Jwt jwt) {
    return ticketViews.closedTicketsOf(jwt.getSubject()).stream()
        .map(AssignedTicketResponse::from)
        .toList();
  }
}
