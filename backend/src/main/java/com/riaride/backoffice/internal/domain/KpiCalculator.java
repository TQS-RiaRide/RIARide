package com.riaride.backoffice.internal.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Computes a hotel's service KPIs for a month (RIA-122), as the Product Owner defined them
 * (RIA-127).
 *
 * <ul>
 *   <li>Utilization: trip time of the trips started at the hotel's hubs over the time its bikes
 *       were in the fleet during the month (a bike registered during the month counts from then).
 *   <li>Availability against the SLA: the share of the tickets closed in the month that were closed
 *       by their deadline, and 100 % when none was closed, since none was late (RIA-1131).
 *   <li>Trips per day: the trips started at the hotel's hubs over the days of the month.
 *   <li>Time to repair: the mean time from opening to closing of the tickets closed in the month.
 * </ul>
 *
 * <p>A month with nothing in it gives zero, never an error, except for the availability against the
 * SLA, which is then full.
 */
public final class KpiCalculator {

  private static final MathContext PRECISION = MathContext.DECIMAL64;
  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
  private static final BigDecimal SECONDS_PER_HOUR = BigDecimal.valueOf(3600);

  /**
   * Computes the KPIs of one hotel for a month, each rounded half up to one decimal.
   *
   * @param month the reported month
   * @param activity what happened at the hotel in the month
   * @return the hotel's KPIs, in percent, trips per day and hours
   */
  public HotelKpis calculate(ReportingMonth month, HotelActivity activity) {
    BigDecimal tripsPerDay =
        BigDecimal.valueOf(activity.trips()).divide(BigDecimal.valueOf(month.days()), PRECISION);
    return new HotelKpis(
        activity.trips(),
        rounded(utilization(month, activity)),
        rounded(availability(activity.tickets())),
        rounded(tripsPerDay),
        rounded(averageRepairHours(activity.tickets())));
  }

  private static BigDecimal utilization(ReportingMonth month, HotelActivity activity) {
    Duration fleetTime =
        activity.bikesRegisteredAt().stream()
            .map(registeredAt -> timeInFleet(month, registeredAt))
            .reduce(Duration.ZERO, Duration::plus);
    return percent(seconds(activity.tripTime()), seconds(fleetTime));
  }

  // The part of the month after the bike was registered.
  private static Duration timeInFleet(ReportingMonth month, Instant registeredAt) {
    Instant from = registeredAt.isAfter(month.from()) ? registeredAt : month.from();
    return from.isBefore(month.to()) ? Duration.between(from, month.to()) : Duration.ZERO;
  }

  private static BigDecimal availability(List<ClosedTicket> tickets) {
    if (tickets.isEmpty()) {
      return HUNDRED;
    }
    long onTime = tickets.stream().filter(ClosedTicket::isWithinSla).count();
    return percent(BigDecimal.valueOf(onTime), BigDecimal.valueOf(tickets.size()));
  }

  private static BigDecimal averageRepairHours(List<ClosedTicket> tickets) {
    if (tickets.isEmpty()) {
      return BigDecimal.ZERO;
    }
    Duration total =
        tickets.stream().map(ClosedTicket::repairTime).reduce(Duration.ZERO, Duration::plus);
    return seconds(total)
        .divide(SECONDS_PER_HOUR, PRECISION)
        .divide(BigDecimal.valueOf(tickets.size()), PRECISION);
  }

  // part / whole in percent; zero when there is no whole to divide by.
  private static BigDecimal percent(BigDecimal part, BigDecimal whole) {
    if (whole.signum() == 0) {
      return BigDecimal.ZERO;
    }
    return part.multiply(HUNDRED).divide(whole, PRECISION);
  }

  private static BigDecimal seconds(Duration duration) {
    return BigDecimal.valueOf(duration.getSeconds());
  }

  private static BigDecimal rounded(BigDecimal value) {
    return value.setScale(1, RoundingMode.HALF_UP);
  }
}
