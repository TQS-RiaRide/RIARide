package com.riaride.accounts.internal.web;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jwt.Jwt;

// The hotel a manager manages, from the token's hotel_id claim. A token without a valid hotel_id
// manages no hotel.
final class ManagedHotelClaim {

  private static final Logger log = LoggerFactory.getLogger(ManagedHotelClaim.class);

  private static final String HOTEL_ID_CLAIM = "hotel_id";

  private ManagedHotelClaim() {}

  static UUID of(Jwt token) {
    var hotelId = token.getClaimAsString(HOTEL_ID_CLAIM);
    if (hotelId == null) {
      return null;
    }
    try {
      return UUID.fromString(hotelId);
    } catch (IllegalArgumentException invalid) {
      // The claim value is not logged; a misconfigured Keycloak user is the likely cause.
      log.debug("Ignoring a hotel_id claim that is not a UUID");
      return null;
    }
  }
}
