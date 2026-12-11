package com.riaride.backoffice.internal.application;

import com.riaride.accounts.HotelDirectory;
import com.riaride.accounts.HotelSummary;
import com.riaride.backoffice.internal.domain.ClosedTicket;
import com.riaride.backoffice.internal.domain.HotelActivity;
import com.riaride.backoffice.internal.domain.KpiCalculator;
import com.riaride.backoffice.internal.domain.ReportingMonth;
import com.riaride.fleet.HotelBike;
import com.riaride.fleet.HotelFleet;
import com.riaride.fleet.HotelHub;
import com.riaride.maintenance.RepairHistory;
import com.riaride.maintenance.RepairedTicket;
import com.riaride.trips.HubTripTotals;
import com.riaride.trips.TripStatistics;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Computes the service KPIs of a month per hotel (RIA-122, story 8.3).
 *
 * <p>A trip counts for the hotel of the hub it started at (Product Owner decision, RIA-127); a
 * bike, and its tickets, for the hotel of the hub it is docked at now (the only link from a bike to
 * a hotel; architecture, section 7), so a bike ridden, retired or deactivated when the KPIs are
 * read counts for no hotel, nor do its tickets. The default month is the last one in Lisbon time;
 * the current month is computed up to now (RIA-1151), and a month that has not started is refused.
 */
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

  /**
   * Returns the KPIs of a month for every hotel the viewer may see, ordered by hotel name.
   *
   * <p>The month is taken in the clock's zone. A viewer who sees no hotel gets an empty list.
   *
   * @param viewer who is asking, which decides the hotels included
   * @param month the month to report, or {@code null} for the last month
   * @return the month and the KPIs of each visible hotel
   * @throws MonthNotStartedException if the month has not started yet
   */
  public ServiceKpis kpis(KpiViewer viewer, YearMonth month) {
    ReportingMonth asked =
        month == null ? ReportingMonth.previous(clock) : new ReportingMonth(month, clock.getZone());
    Instant now = clock.instant();
    if (!asked.hasStartedAt(now)) {
      throw new MonthNotStartedException();
    }
    ReportingMonth period = asked.asOf(now);
    List<HotelSummary> visible =
        hotels.findAll().stream()
            .filter(hotel -> viewer.canSee(hotel.id()))
            .sorted(Comparator.comparing(HotelSummary::name))
            .toList();
    if (visible.isEmpty()) {
      return new ServiceKpis(period.month(), List.of());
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
    return new ServiceKpis(period.month(), perHotel);
  }

  private MonthActivity activityOf(ReportingMonth period) {
    Map<UUID, UUID> hotelOfHub =
        fleet.hotelHubs().stream().collect(Collectors.toMap(HotelHub::hubId, HotelHub::hotelId));
    List<HotelBike> fleetBikes = fleet.bikesAtHotelHubs();
    Map<UUID, UUID> hotelOfBike =
        fleetBikes.stream().collect(Collectors.toMap(HotelBike::vehicleId, HotelBike::hotelId));
    Map<UUID, List<HubTripTotals>> tripsByHotel =
        trips.tripsStartedByStartHub(period.from(), period.to()).stream()
            .filter(total -> hotelOfHub.containsKey(total.hubId()))
            .collect(Collectors.groupingBy(total -> hotelOfHub.get(total.hubId())));
    Map<UUID, List<RepairedTicket>> ticketsByHotel =
        repairs.repairedBetween(period.from(), period.to()).stream()
            .filter(ticket -> hotelOfBike.containsKey(ticket.vehicleId()))
            .collect(Collectors.groupingBy(ticket -> hotelOfBike.get(ticket.vehicleId())));
    Map<UUID, List<Instant>> bikesByHotel =
        fleetBikes.stream()
            .collect(
                Collectors.groupingBy(
                    HotelBike::hotelId,
                    Collectors.mapping(HotelBike::registeredAt, Collectors.toList())));
    return new MonthActivity(bikesByHotel, tripsByHotel, ticketsByHotel);
  }

  // The month's bikes, trips and tickets, grouped by hotel.
  private record MonthActivity(
      Map<UUID, List<Instant>> bikes,
      Map<UUID, List<HubTripTotals>> trips,
      Map<UUID, List<RepairedTicket>> tickets) {

    HotelActivity ofHotel(UUID hotelId) {
      List<HubTripTotals> tripTotals = trips.getOrDefault(hotelId, List.of());
      long tripCount = tripTotals.stream().mapToLong(HubTripTotals::trips).sum();
      Duration tripTime =
          tripTotals.stream().map(HubTripTotals::tripTime).reduce(Duration.ZERO, Duration::plus);
      List<ClosedTicket> closed =
          tickets.getOrDefault(hotelId, List.of()).stream()
              .map(t -> new ClosedTicket(t.openedAt(), t.resolvedAt(), t.slaDueAt()))
              .toList();
      return new HotelActivity(bikes.getOrDefault(hotelId, List.of()), tripCount, tripTime, closed);
    }
  }
}
