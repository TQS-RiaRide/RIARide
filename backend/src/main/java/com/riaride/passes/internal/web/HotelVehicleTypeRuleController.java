package com.riaride.passes.internal.web;

import com.riaride.passes.internal.application.HotelRuleEditor;
import com.riaride.passes.internal.application.HotelVehicleTypeRuleService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Per-hotel allowed vehicle types (RIA-3823, BR14). SecurityConfiguration also restricts
// /api/v1/usage-rules/hotels and /api/v1/usage-rules/hotels/* to HOTEL_MANAGER and ADMIN.
@RestController
@RequestMapping("/api/v1/usage-rules/hotels")
@PreAuthorize("hasAnyRole('HOTEL_MANAGER', 'ADMIN')")
class HotelVehicleTypeRuleController {

  private static final Logger log = LoggerFactory.getLogger(HotelVehicleTypeRuleController.class);
  private static final String ROLE_ADMIN = "ROLE_ADMIN";
  private static final String HOTEL_ID_CLAIM = "hotel_id";

  private final HotelVehicleTypeRuleService rules;

  HotelVehicleTypeRuleController(HotelVehicleTypeRuleService rules) {
    this.rules = rules;
  }

  @GetMapping
  List<HotelVehicleTypeRuleResponse> list(JwtAuthenticationToken authentication) {
    return rules.listFor(editor(authentication)).stream()
        .map(HotelVehicleTypeRuleResponse::from)
        .toList();
  }

  @PutMapping("/{hotelId}")
  HotelVehicleTypeRuleResponse change(
      @PathVariable UUID hotelId,
      @Valid @RequestBody HotelVehicleTypeRuleRequest request,
      JwtAuthenticationToken authentication) {
    return HotelVehicleTypeRuleResponse.from(
        rules.change(hotelId, request.allowedTypes(), editor(authentication)));
  }

  private static HotelRuleEditor editor(JwtAuthenticationToken authentication) {
    var isAdmin =
        authentication.getAuthorities().stream()
            .anyMatch(authority -> ROLE_ADMIN.equals(authority.getAuthority()));
    return isAdmin
        ? HotelRuleEditor.admin()
        : HotelRuleEditor.managerOf(managedHotel(authentication.getToken()));
  }

  private static UUID managedHotel(Jwt token) {
    var hotelId = token.getClaimAsString(HOTEL_ID_CLAIM);
    if (hotelId == null) {
      return null;
    }
    try {
      return UUID.fromString(hotelId);
    } catch (IllegalArgumentException invalid) {
      log.debug("Ignoring a hotel_id claim that is not a UUID");
      return null;
    }
  }
}
