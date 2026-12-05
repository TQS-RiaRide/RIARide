package com.riaride.backoffice.internal.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

// Computes a hotel's service KPIs for a month (RIA-122, story 8.3):
// - utilization: ride time of the trips ended at the hotel's hubs over its bike hours;
// - availability: bike hours not lost to open maintenance tickets over its bike hours, below the
//   SLA when under the target (overlapping tickets of one bike count once);
// - trips per day: trips ended at the hotel's hubs over the days of the month;
// - time to repair: mean of resolvedAt - openedAt of the tickets resolved in the month.
// A month with nothing in it gives zero, never an error; a hotel with no bikes is not flagged.
public final class KpiCalculator {

  private static final MathContext PRECISION = MathContext.DECIMAL64;
  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
  private static final BigDecimal SECONDS_PER_HOUR = BigDecimal.valueOf(3600);

  private final BigDecimal availabilityTargetPct;

  public KpiCalculator(BigDecimal availabilityTargetPct) {
    this.availabilityTargetPct = Objects.requireNonNull(availabilityTargetPct);
  }

  public BigDecimal availabilityTargetPct() {
    return availabilityTargetPct;
  }

  public HotelKpis calculate(ReportingMonth month, HotelActivity activity) {
    BigDecimal bikeSeconds = seconds(month.length()).multiply(BigDecimal.valueOf(activity.bikes()));
    BigDecimal tripsPerDay =
        BigDecimal.valueOf(activity.trips()).divide(BigDecimal.valueOf(month.days()), PRECISION);
    if (bikeSeconds.signum() == 0) {
      return new HotelKpis(
          BigDecimal.ZERO,
          BigDecimal.ZERO,
          false,
          rounded(tripsPerDay),
          averageRepair(month, activity));
    }
    BigDecimal utilization = percentOf(seconds(activity.rideTime()), bikeSeconds);
    BigDecimal downtime = seconds(downtimeInside(month, activity.tickets()));
    BigDecimal availability = HUNDRED.subtract(percentOf(downtime, bikeSeconds));
    return new HotelKpis(
        rounded(utilization),
        rounded(availability),
        availability.compareTo(availabilityTargetPct) < 0,
        rounded(tripsPerDay),
        averageRepair(month, activity));
  }

  private static BigDecimal averageRepair(ReportingMonth month, HotelActivity activity) {
    List<Duration> repairs =
        activity.tickets().stream()
            .filter(ticket -> ticket.isResolvedDuring(month))
            .map(ticket -> Duration.between(ticket.openedAt(), ticket.resolvedAt()))
            .toList();
    if (repairs.isEmpty()) {
      return rounded(BigDecimal.ZERO);
    }
    BigDecimal total = seconds(repairs.stream().reduce(Duration.ZERO, Duration::plus));
    BigDecimal hours = total.divide(SECONDS_PER_HOUR, PRECISION);
    return rounded(hours.divide(BigDecimal.valueOf(repairs.size()), PRECISION));
  }

  // The time each bike was out of service inside the month, its overlapping tickets merged.
  private static Duration downtimeInside(ReportingMonth month, List<Downtime> tickets) {
    Map<UUID, List<Downtime>> byBike =
        tickets.stream().collect(Collectors.groupingBy(Downtime::vehicleId));
    return byBike.values().stream()
        .map(bikeTickets -> mergedDowntime(month, bikeTickets))
        .reduce(Duration.ZERO, Duration::plus);
  }

  private static Duration mergedDowntime(ReportingMonth month, List<Downtime> tickets) {
    List<Period> periods =
        tickets.stream()
            .map(ticket -> Period.clipped(ticket, month))
            .filter(Period::isNotEmpty)
            .sorted(Comparator.comparing(Period::start))
            .toList();
    Duration total = Duration.ZERO;
    Instant coveredUntil = month.from();
    for (Period period : periods) {
      Instant start = latest(period.start(), coveredUntil);
      if (start.isBefore(period.end())) {
        total = total.plus(Duration.between(start, period.end()));
        coveredUntil = period.end();
      }
    }
    return total;
  }

  private static BigDecimal percentOf(BigDecimal part, BigDecimal whole) {
    return part.multiply(HUNDRED).divide(whole, PRECISION);
  }

  private static BigDecimal seconds(Duration duration) {
    return BigDecimal.valueOf(duration.getSeconds());
  }

  private static BigDecimal rounded(BigDecimal value) {
    return value.setScale(1, RoundingMode.HALF_UP);
  }

  private static Instant latest(Instant a, Instant b) {
    return a.isAfter(b) ? a : b;
  }

  private static Instant earliest(Instant a, Instant b) {
    return a.isBefore(b) ? a : b;
  }

  // A ticket's time out of service, cut to the month; an open ticket runs to the month's end.
  private record Period(Instant start, Instant end) {

    static Period clipped(Downtime ticket, ReportingMonth month) {
      Instant end =
          ticket.resolvedAt() == null ? month.to() : earliest(ticket.resolvedAt(), month.to());
      return new Period(latest(ticket.openedAt(), month.from()), end);
    }

    boolean isNotEmpty() {
      return start.isBefore(end);
    }
  }
}
