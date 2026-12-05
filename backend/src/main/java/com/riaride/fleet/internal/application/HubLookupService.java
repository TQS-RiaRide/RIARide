package com.riaride.fleet.internal.application;

import com.riaride.fleet.HubInfo;
import com.riaride.fleet.HubLookup;
import com.riaride.fleet.internal.domain.BookingBatteryPolicy;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Two queries whatever the number of hubs: the hubs, then the bikes docked at them (RIA-116).
@Service
class HubLookupService implements HubLookup {

  private final HubRepository hubs;
  private final VehicleRepository vehicles;
  private final BookingBatteryPolicy policy;

  HubLookupService(HubRepository hubs, VehicleRepository vehicles, BookingBatteryPolicy policy) {
    this.hubs = hubs;
    this.vehicles = vehicles;
    this.policy = policy;
  }

  @Override
  @Transactional(readOnly = true)
  public List<HubInfo> find(Collection<UUID> hubIds) {
    if (hubIds.isEmpty()) {
      return List.of();
    }
    Map<UUID, Long> bookable =
        vehicles.findByHubIdIn(hubIds).stream()
            .filter(vehicle -> vehicle.isBookable(policy))
            .collect(Collectors.groupingBy(Vehicle::getHubId, Collectors.counting()));
    return hubs.findAllById(hubIds).stream()
        .map(hub ->
            new HubInfo(
                hub.getId(),
                hub.getName(),
                hub.getHotelId(),
                bookable.getOrDefault(hub.getId(), 0L).intValue()))
        .toList();
  }
}
