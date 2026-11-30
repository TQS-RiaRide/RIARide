package com.riaride.maintenance.internal.web;

// The Keycloak user id of the technician to give the ticket to (RIA-93).
record AssignTechnicianRequest(String technicianId) {}
