package com.riaride.backoffice.internal.application;

import com.riaride.accounts.HotelDirectory;
import com.riaride.accounts.HotelSummary;
import com.riaride.backoffice.internal.domain.Downtime;
import com.riaride.backoffice.internal.domain.HotelActivity;
import com.riaride.backoffice.internal.domain.KpiCalculator;
import com.riaride.backoffice.internal.domain.ReportingMonth;
import com.riaride.fleet.HotelBike;
import com.riaride.fleet.HotelFleet;
import com.riaride.fleet.HotelHub;
import com.riaride.maintenance.RepairHistory;
import com.riaride.maintenance.TicketPeriod;
import com.riaride.trips.HubTripTotals;
import com.riaride.trips.TripStatistics;
import java.time.Clock;
import java.time.Duration;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

// The service KPIs of a month per hotel (RIA-122, story 8.3). A trip counts for the hotel of the
// hub
// it ended at; a bike, and its tickets, for the hotel of the hub it is docked at now (the only link
// from a bike to a hotel; architecture, section 7). The default month is the last one in Lisbon
// time; a month that is not over is refused, as its KPIs would still change.
@Service
public class KpiService {

  private final HotelDirectory hotels;
  private final HotelFleet fleet;
  private final TripStatistics trips;
  private final RepairHistory repairs;
  private final KpiCalculator calculator;
  private final Clock clock;

  KpiService(
      HotelDirectory hotels,
      HotelFleet fleet,
      TripStatistics trips,
      RepairHistory repairs,
      KpiCalculator calculator,
      Clock clock) {
    this.hotels = hotels;
    this.fleet = fleet;
    this.trips = trips;
    this.repairs = repairs;
    this.calculator = calculator;
    this.clock = clock;
  }

  // month null: the last month.
  public ServiceKpis kpis(KpiViewer viewer, YearMonth month) {
    ReportingMonth period =
        month == null ? ReportingMonth.previous(clock) : new ReportingMonth(month, clock.getZone());
    if (!period.isOverAt(clock.instant())) {
      throw new MonthNotOverException();
    }
    List<HotelSummary> visible =
        hotels.findAll().stream()
            .filter(hotel -> viewer.canSee(hotel.id()))
            .sorted(Comparator.comparing(HotelSummary::name))
            .toList();
    if (visible.isEmpty()) {
      return new ServiceKpis(period.month(), calculator.availabilityTargetPct(), List.of());
    }
    MonthActivity activity = activityOf(period);
    List<HotelServiceKpis> perHotel =
        visible.stream()
            .map(hotel ->
                new HotelServiceKpis(
                    hotel.id(),
                    hotel.name(),
                    calculator.calculate(period, activity.ofHotel(hotel.id()))))
            .toList();
    return new ServiceKpis(period.month(), calculator.availabilityTargetPct(), perHotel);
  }

  private MonthActivity activityOf(ReportingMonth period) {
    Map<UUID, UUID> hotelOfHub =
        fleet.hotelHubs().stream().collect(Collectors.toMap(HotelHub::hubId, HotelHub::hotelId));
    Map<UUID, UUID> hotelOfBike =
        fleet.bikesAtHotelHubs().stream()
            .collect(Collectors.toMap(HotelBike::vehicleId, HotelBike::hotelId));
    Map<UUID, List<HubTripTotals>> tripsByHotel =
        trips.endedTripsByEndHub(period.from(), period.to()).stream()
            .filter(total -> hotelOfHub.containsKey(total.hubId()))
            .collect(Collectors.groupingBy(total -> hotelOfHub.get(total.hubId())));
    Map<UUID, List<TicketPeriod>> ticketsByHotel =
        repairs.ticketsOverlapping(period.from(), period.to()).stream()
            .filter(ticket -> hotelOfBike.containsKey(ticket.vehicleId()))
            .collect(Collectors.groupingBy(ticket -> hotelOfBike.get(ticket.vehicleId())));
    Map<UUID, Long> bikesByHotel =
        hotelOfBike.values().stream()
            .collect(Collectors.groupingBy(hotelId -> hotelId, Collectors.counting()));
    return new MonthActivity(bikesByHotel, tripsByHotel, ticketsByHotel);
  }

  // The month's trips, tickets and bikes, grouped by hotel.
  private record MonthActivity(
      Map<UUID, Long> bikes,
      Map<UUID, List<HubTripTotals>> trips,
      Map<UUID, List<TicketPeriod>> tickets) {

    HotelActivity ofHotel(UUID hotelId) {
      List<HubTripTotals> tripTotals = trips.getOrDefault(hotelId, List.of());
      long tripCount = tripTotals.stream().mapToLong(HubTripTotals::trips).sum();
      Duration rideTime =
          tripTotals.stream().map(HubTripTotals::rideTime).reduce(Duration.ZERO, Duration::plus);
      List<Downtime> downtime =
          tickets.getOrDefault(hotelId, List.of()).stream()
              .map(t -> new Downtime(t.vehicleId(), t.openedAt(), t.resolvedAt()))
              .toList();
      int bikeCount = Math.toIntExact(bikes.getOrDefault(hotelId, 0L));
      return new HotelActivity(bikeCount, tripCount, rideTime, downtime);
    }
  }
}
