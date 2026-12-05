package com.riaride.backoffice.internal.application;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

// The service KPIs of a month for the hotels the caller sees, by hotel name (RIA-122).
public record ServiceKpis(YearMonth month, BigDecimal slaTargetPct, List<HotelServiceKpis> hotels) {

  public ServiceKpis {
    hotels = List.copyOf(hotels);
  }
}
