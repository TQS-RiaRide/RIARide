package com.riaride.backoffice.internal.application;

import java.time.YearMonth;
import java.util.List;

// The service KPIs of a month for the hotels the caller sees, by hotel name (RIA-122).
public record ServiceKpis(YearMonth month, List<HotelServiceKpis> hotels) {

  public ServiceKpis {
    hotels = List.copyOf(hotels);
  }
}
