package com.riaride.backoffice.internal.application;

import com.riaride.backoffice.internal.domain.HotelKpis;
import java.util.UUID;

public record HotelServiceKpis(UUID hotelId, String hotelName, HotelKpis kpis) {}
