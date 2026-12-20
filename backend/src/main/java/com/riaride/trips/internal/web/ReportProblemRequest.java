package com.riaride.trips.internal.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// What is wrong with the bike of the trip (RIA-133); the bike is the trip's.
record ReportProblemRequest(@NotBlank @Size(max = 500) String description) {}
