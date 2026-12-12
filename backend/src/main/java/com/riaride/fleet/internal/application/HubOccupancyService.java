package com.riaride.fleet.internal.application;

import com.riaride.fleet.HubOccupancies;
import com.riaride.fleet.HubOccupancyView;
import com.riaride.fleet.internal.domain.HubOccupancyRule;
import java.util.List;
import org.springframework.stereotype.Service;

// Gives the maintenance module's fleet dashboard (RIA-120) every hub with its occupancy level. The
// hub list does the reading; this only classifies.
@Service
class HubOccupancyService implements HubOccupancies {

  private final ListHubsService hubs;

  HubOccupancyService(ListHubsService hubs) {
    this.hubs = hubs;
  }

  @Override
  public List<HubOccupancyView> all() {
    return hubs.list().stream()
        .map(listed ->
            new HubOccupancyView(
                listed.hub().getId(),
                listed.hub().getName(),
                listed.hotelName(),
                listed.hub().getCapacity(),
                (int) listed.dockedBikes(),
                HubOccupancyRule.classify(listed.dockedBikes(), listed.hub().getCapacity())))
        .toList();
  }
}
