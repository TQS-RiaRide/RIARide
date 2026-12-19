package com.riaride.trips.internal.web;

import java.util.UUID;

// The ticket opened for the guest's problem report (RIA-133).
record ProblemReportResponse(UUID ticketId) {}
