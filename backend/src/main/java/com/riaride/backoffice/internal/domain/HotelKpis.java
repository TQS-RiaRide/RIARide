package com.riaride.backoffice.internal.domain;

import java.math.BigDecimal;

/**
 * The four service KPIs of one hotel for one month (RIA-122), each rounded to one decimal, and the
 * number of trips that started at its hubs.
 *
 * @param trips the trips that started at the hotel's hubs
 * @param utilizationPct trip time over the time the hotel's bikes were in the fleet, in percent
 * @param availabilityPct the share of tickets closed by their SLA deadline, in percent
 * @param tripsPerDay the trips over the days of the month
 * @param avgHoursToRepair the mean time from opening to closing of the tickets, in hours
 */
public record HotelKpis(
    long trips,
    BigDecimal utilizationPct,
    BigDecimal availabilityPct,
    BigDecimal tripsPerDay,
    BigDecimal avgHoursToRepair) {}
