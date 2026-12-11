package com.riaride.fleet.internal.web;

import com.riaride.fleet.internal.application.UpdateHubCommand;
import jakarta.validation.constraints.NotNull;

// A hub's new name and position (RIA-1149). Their rules are the domain's (Hub.revise); here only
// the numbers' presence is checked, since the domain takes plain numbers.
record UpdateHubRequest(
    String name,
    @NotNull(message = "The latitude is required.") Double latitude,
    @NotNull(message = "The longitude is required.") Double longitude) {

  UpdateHubCommand toCommand() {
    return new UpdateHubCommand(name, latitude, longitude);
  }
}
