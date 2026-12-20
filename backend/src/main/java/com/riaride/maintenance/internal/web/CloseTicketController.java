package com.riaride.maintenance.internal.web;

import com.riaride.maintenance.internal.application.CloseTicketService;
import com.riaride.maintenance.internal.application.TicketViews;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// The technician assigned to a ticket closes it after the repair, and its bike returns to service
// (RIA-94): POST /api/v1/tickets/{id}/close, with an optional resolution note (RIA-1145). A POST,
// since a second close is refused (409) instead of changing nothing. The technician is the token's
// subject, their Keycloak user id. SecurityConfiguration also restricts it to technicians, so
// another role gets 403 before the
// path is read.
@RestController
class CloseTicketController {

  private final CloseTicketService closeTicket;
  private final TicketViews ticketViews;

  CloseTicketController(CloseTicketService closeTicket, TicketViews ticketViews) {
    this.closeTicket = closeTicket;
    this.ticketViews = ticketViews;
  }

  @PostMapping("/api/v1/tickets/{id}/close")
  @PreAuthorize("hasRole('TECHNICIAN')")
  AssignedTicketResponse close(
      @PathVariable UUID id,
      @RequestBody(required = false) CloseTicketRequest request,
      @AuthenticationPrincipal Jwt jwt) {
    var note = request == null ? null : request.resolutionNote();
    var damage = request != null && request.damageAttributed();
    var ticket = closeTicket.close(id, jwt.getSubject(), note, damage);
    return AssignedTicketResponse.from(ticketViews.of(ticket));
  }
}
