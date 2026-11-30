package com.riaride.accounts.internal.web;

import com.riaride.accounts.Technician;

// A technician in GET /api/v1/technicians (RIA-93): the Keycloak user id to assign the ticket to,
// and the name to show.
record TechnicianResponse(String id, String name) {

  static TechnicianResponse from(Technician technician) {
    return new TechnicianResponse(technician.id(), technician.name());
  }
}
