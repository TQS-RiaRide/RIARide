package com.riaride.maintenance.internal.web;

// What the technician repaired, at most 500 characters; optional, as is the body (RIA-1145).
record CloseTicketRequest(String resolutionNote) {}
