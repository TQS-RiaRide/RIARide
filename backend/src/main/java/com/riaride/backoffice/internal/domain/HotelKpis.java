package com.riaride.backoffice.internal.domain;

import java.math.BigDecimal;

// The four service KPIs of one hotel for one month (RIA-122), each rounded to one decimal, and the
// number of trips that started at its hubs.
public record HotelKpis(
    long trips,
    BigDecimal utilizationPct,
    BigDecimal availabilityPct,
    BigDecimal tripsPerDay,
    BigDecimal avgHoursToRepair) {}
