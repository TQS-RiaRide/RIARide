package com.riaride.backoffice.internal.application;

import java.time.YearMonth;
import java.util.List;

/**
 * The service KPIs of a month for the hotels the caller sees, by hotel name (RIA-122).
 *
 * @param month the reported month
 * @param hotels the KPIs of each visible hotel, ordered by hotel name; copied, so unmodifiable
 */
public record ServiceKpis(YearMonth month, List<HotelServiceKpis> hotels) {

  /** Copies the hotels into an unmodifiable list; a {@code null} list or element is rejected. */
  public ServiceKpis {
    hotels = List.copyOf(hotels);
  }
}
