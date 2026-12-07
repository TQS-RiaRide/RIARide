package com.riaride.maintenance.internal.web;

import com.riaride.maintenance.internal.application.AssignTechnicianService;
import com.riaride.maintenance.internal.application.TicketViews;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// An operator or admin assigns an open ticket to a technician (RIA-93):
// PUT /api/v1/tickets/{id}/technician. Assigning the technician the ticket already has changes
// nothing, as PUT allows. A technician lists their open tickets: GET
// /api/v1/tickets/assigned-to-me. Operators and admins list every open ticket: GET
// /api/v1/tickets/open (RIA-1090).
// SecurityConfiguration also restricts both to these roles, so another role gets 403 before the
// body or the path is read.
@RestController
class TicketAssignmentController {

  private final AssignTechnicianService assignTechnician;
  private final TicketViews ticketViews;

  TicketAssignmentController(AssignTechnicianService assignTechnician, TicketViews ticketViews) {
    this.assignTechnician = assignTechnician;
    this.ticketViews = ticketViews;
  }

  @PutMapping("/api/v1/tickets/{id}/technician")
  @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN')")
  AssignedTicketResponse assign(
      @PathVariable UUID id, @RequestBody AssignTechnicianRequest request) {
    var ticket = assignTechnician.assign(id, request.technicianId());
    return AssignedTicketResponse.from(ticketViews.of(ticket));
  }

  // Every open ticket, earliest deadline first (RIA-1090), so a ticket opened elsewhere or not
  // assigned right away can still be assigned.
  @GetMapping("/api/v1/tickets/open")
  @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN')")
  List<AssignedTicketResponse> open() {
    return ticketViews.openTickets().stream().map(AssignedTicketResponse::from).toList();
  }

  // The technician is the token's subject, their Keycloak user id.
  @GetMapping("/api/v1/tickets/assigned-to-me")
  @PreAuthorize("hasRole('TECHNICIAN')")
  List<AssignedTicketResponse> assignedToMe(@AuthenticationPrincipal Jwt jwt) {
    return ticketViews.openTicketsAssignedTo(jwt.getSubject()).stream()
        .map(AssignedTicketResponse::from)
        .toList();
  }
}
