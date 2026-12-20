package com.riaride.maintenance.internal.web;

import com.riaride.maintenance.internal.application.TicketView;
import java.time.Instant;
import java.util.UUID;

// A ticket with the current state of its bike, as RIA-92's TicketResponse, plus the technician it
// is assigned to and since when (RIA-93). Both are null for a ticket assigned to nobody.
// resolvedAt is when its technician closed it (RIA-94), null while it is open. outOfSla says
// whether the ticket went past its SLA deadline, and outOfSlaAt when the platform marked it
// (RIA-95), null for a ticket within its deadline or resolved in time. hubName is the hub the bike
// is docked at now, null for a bike with no hub, and resolutionNote what its technician wrote when
// closing it, null if nothing (RIA-1145). linkedToGuest says whether the ticket is linked to the
// pass
// of the guest who used the bike, and damageAttributedToGuest whether its technician blamed that
// guest for the damage (RIA-114).
record AssignedTicketResponse(
    UUID id,
    String vehicleCode,
    String status,
    String description,
    Instant openedAt,
    Instant slaDueAt,
    String vehicleStatus,
    boolean maintenancePending,
    String technicianId,
    Instant assignedAt,
    Instant resolvedAt,
    boolean outOfSla,
    Instant outOfSlaAt,
    String hubName,
    String resolutionNote,
    String faultCode,
    boolean batterySwapped,
    boolean linkedToGuest,
    boolean damageAttributedToGuest) {

  static AssignedTicketResponse from(TicketView view) {
    var ticket = view.ticket();
    var vehicle = view.vehicle();
    return new AssignedTicketResponse(
        ticket.getId(),
        vehicle.code(),
        ticket.getStatus().name(),
        ticket.getDescription(),
        ticket.getOpenedAt(),
        ticket.getSlaDueAt(),
        vehicle.status(),
        vehicle.maintenancePending(),
        ticket.getTechnicianId(),
        ticket.getAssignedAt(),
        ticket.getResolvedAt(),
        ticket.isOutOfSla(),
        ticket.getOutOfSlaAt(),
        vehicle.hubName(),
        ticket.getResolutionNote(),
        ticket.getFaultCode(),
        ticket.isBatterySwapped(),
        ticket.getPassId() != null,
        ticket.isDamageAttributed());
  }
}
