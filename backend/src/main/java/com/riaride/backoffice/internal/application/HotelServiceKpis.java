package com.riaride.backoffice.internal.application;

import com.riaride.backoffice.internal.domain.HotelKpis;
import java.util.UUID;

/**
 * The service KPIs of one hotel for a month, as the backoffice shows them (RIA-122).
 *
 * @param hotelId the hotel
 * @param hotelName the hotel's name, by which the hotels are listed
 * @param kpis the hotel's KPIs for the month
 */
public record HotelServiceKpis(UUID hotelId, String hotelName, HotelKpis kpis) {}
