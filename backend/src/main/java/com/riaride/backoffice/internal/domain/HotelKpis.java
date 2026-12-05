package com.riaride.backoffice.internal.domain;

import java.math.BigDecimal;

// The four service KPIs of one hotel for one month (RIA-122), each rounded to one decimal.
public record HotelKpis(
    BigDecimal utilizationPct,
    BigDecimal availabilityPct,
    boolean belowSla,
    BigDecimal tripsPerDay,
    BigDecimal avgHoursToRepair) {}
