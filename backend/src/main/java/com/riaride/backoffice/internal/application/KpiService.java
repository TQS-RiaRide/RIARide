package com.riaride.backoffice.internal.application;

import com.riaride.accounts.HotelDirectory;
import com.riaride.accounts.HotelSummary;
import com.riaride.backoffice.internal.domain.BikeTrip;
import com.riaride.backoffice.internal.domain.BikeWhereabouts;
import com.riaride.backoffice.internal.domain.ClosedTicket;
import com.riaride.backoffice.internal.domain.HotelActivity;
import com.riaride.backoffice.internal.domain.HubPeriod;
import com.riaride.backoffice.internal.domain.KpiCalculator;
import com.riaride.backoffice.internal.domain.ReportingMonth;
import com.riaride.fleet.FleetBike;
import com.riaride.fleet.HotelFleet;
import com.riaride.fleet.HotelHub;
import com.riaride.maintenance.RepairHistory;
import com.riaride.maintenance.RepairedTicket;
import com.riaride.trips.HubTripTotals;
import com.riaride.trips.StartedTrip;
import com.riaride.trips.TripStatistics;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Computes the service KPIs of a month per hotel (RIA-122, story 8.3).
 *
 * <p>A trip counts for the hotel of the hub it started at (Product Owner decision, RIA-127); a
 * bike's time for the hotel of the hub it was at then, and a ticket for the hotel of the hub its
 * bike was at when it was opened (Product Owner decision, RIA-1130), as BikeWhereabouts finds them
 * from the bike's trips. So a closed month does not change when a bike moves later. A bike retired
 * or deactivated when the KPIs are read counts for no hotel, nor do its tickets. The default month
 * is the last one in Lisbon time; the current month is computed up to now (RIA-1151), and a month
 * that has not started is refused.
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
    List<RepairedTicket> repaired = repairs.repairedBetween(period.from(), period.to());
    // A ticket closed in the month may have been opened before it: where its bike was then counts.
    Instant since =
        repaired.stream()
            .map(RepairedTicket::openedAt)
            .filter(openedAt -> openedAt.isBefore(period.from()))
            .min(Comparator.naturalOrder())
            .orElse(period.from());
    Map<UUID, List<BikeTrip>> tripsOfBike =
        trips.startedTripsAround(since, period.to()).stream()
            .collect(
                Collectors.groupingBy(
                    StartedTrip::vehicleId,
                    Collectors.mapping(
                        trip ->
                            new BikeTrip(
                                trip.startHubId(),
                                trip.startedAt(),
                                trip.endHubId(),
                                trip.endedAt()),
                        Collectors.toList())));
    Map<UUID, BikeWhereabouts> whereabouts = new HashMap<>();
    Map<UUID, Duration> fleetTimeByHotel = new HashMap<>();
    for (FleetBike bike : fleet.fleetBikes()) {
      var bikeWhereabouts =
          new BikeWhereabouts(
              bike.registeredAt(),
              bike.hubId(),
              tripsOfBike.getOrDefault(bike.vehicleId(), List.of()));
      whereabouts.put(bike.vehicleId(), bikeWhereabouts);
      for (HubPeriod spent : bikeWhereabouts.periodsBetween(period.from(), period.to())) {
        UUID hotel = hotelOfHub.get(spent.hubId());
        if (hotel != null) {
          fleetTimeByHotel.merge(hotel, spent.duration(), Duration::plus);
        }
      }
    }
    Map<UUID, List<HubTripTotals>> tripsByHotel =
        trips.tripsStartedByStartHub(period.from(), period.to()).stream()
            .filter(total -> hotelOfHub.containsKey(total.hubId()))
            .collect(Collectors.groupingBy(total -> hotelOfHub.get(total.hubId())));
    Map<UUID, List<RepairedTicket>> ticketsByHotel = new HashMap<>();
    for (RepairedTicket ticket : repaired) {
      Optional.ofNullable(whereabouts.get(ticket.vehicleId()))
          .flatMap(bike -> bike.hubAt(ticket.openedAt()))
          .map(hotelOfHub::get)
          .ifPresent(
              hotel -> ticketsByHotel.computeIfAbsent(hotel, h -> new ArrayList<>()).add(ticket));
    }
    return new MonthActivity(fleetTimeByHotel, tripsByHotel, ticketsByHotel);
  }

  // The month's fleet time, trips and tickets, grouped by hotel.
  private record MonthActivity(
      Map<UUID, Duration> fleetTime,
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
      return new HotelActivity(
          fleetTime.getOrDefault(hotelId, Duration.ZERO), tripCount, tripTime, closed);
    }
  }
}
