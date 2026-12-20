package com.riaride.maintenance.internal.web;

// The bike's code (for example EB-701, in any case), what is wrong with it, and an optional
// faultCode (currently only "BATTERY", RIA-3822).
record OpenTicketRequest(String vehicleCode, String description, String faultCode) {}
