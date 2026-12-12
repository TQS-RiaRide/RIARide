package com.riaride.backoffice.internal.web;

import com.riaride.backoffice.internal.application.HotelServiceKpis;
import com.riaride.backoffice.internal.application.ServiceKpis;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

// GET /api/v1/kpis (RIA-122): the month as YYYY-MM and, per hotel, the trips that started at its
// hubs and the four indicators rounded to one decimal.
record KpiResponse(String month, List<HotelKpiResponse> hotels) {

  static KpiResponse from(ServiceKpis kpis) {
    return new KpiResponse(
        kpis.month().toString(), kpis.hotels().stream().map(HotelKpiResponse::from).toList());
  }

  record HotelKpiResponse(
      UUID hotelId,
      String hotelName,
      long trips,
      BigDecimal utilizationPct,
      BigDecimal availabilityPct,
      BigDecimal tripsPerDay,
      BigDecimal avgHoursToRepair) {

    static HotelKpiResponse from(HotelServiceKpis hotel) {
      var kpis = hotel.kpis();
      return new HotelKpiResponse(
          hotel.hotelId(),
          hotel.hotelName(),
          kpis.trips(),
          kpis.utilizationPct(),
          kpis.availabilityPct(),
          kpis.tripsPerDay(),
          kpis.avgHoursToRepair());
    }
  }
}
