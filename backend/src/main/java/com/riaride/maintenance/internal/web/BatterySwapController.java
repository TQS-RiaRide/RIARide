package com.riaride.maintenance.internal.web;

import com.riaride.maintenance.internal.application.BatterySwapService;
import com.riaride.maintenance.internal.application.TicketViews;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// The technician assigned to a battery ticket records a battery swap, setting the bike's battery
// to 100 % and closing the ticket (RIA-3822): POST /api/v1/tickets/{id}/battery-swap.
@RestController
class BatterySwapController {

  private final BatterySwapService batterySwap;
  private final TicketViews ticketViews;

  BatterySwapController(BatterySwapService batterySwap, TicketViews ticketViews) {
    this.batterySwap = batterySwap;
    this.ticketViews = ticketViews;
  }

  @PostMapping("/api/v1/tickets/{id}/battery-swap")
  @PreAuthorize("hasRole('TECHNICIAN')")
  AssignedTicketResponse swapBattery(
      @PathVariable UUID id,
      @RequestBody(required = false) BatterySwapRequest request,
      @AuthenticationPrincipal Jwt jwt) {
    var note = request == null ? null : request.resolutionNote();
    var ticket = batterySwap.swapBattery(id, jwt.getSubject(), note);
    return AssignedTicketResponse.from(ticketViews.of(ticket));
  }
}
