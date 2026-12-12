package com.riaride.maintenance.internal.application;

import com.riaride.fleet.VehicleCondition;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;

/** A ticket with the current code and state of its bike, read through the fleet module's API. */
public record TicketView(MaintenanceTicket ticket, VehicleCondition vehicle) {}
