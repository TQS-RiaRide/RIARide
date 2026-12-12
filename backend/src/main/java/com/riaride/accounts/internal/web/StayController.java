package com.riaride.accounts.internal.web;

import com.riaride.accounts.internal.application.ListStaysService;
import com.riaride.accounts.internal.application.RegisterStayService;
import com.riaride.accounts.internal.application.StayRegistrar;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/stays")
class StayController {

  private static final String ROLE_ADMIN = "ROLE_ADMIN";

  private final RegisterStayService registerStay;
  private final ListStaysService listStays;

  StayController(RegisterStayService registerStay, ListStaysService listStays) {
    this.registerStay = registerStay;
    this.listStays = listStays;
  }

  // The stays that have not ended (RIA-1106): the manager's hotel's, or every hotel's for an admin.
  @GetMapping
  @PreAuthorize("hasAnyRole('HOTEL_MANAGER', 'ADMIN')")
  List<StayResponse> current(JwtAuthenticationToken authentication) {
    return listStays.current(registrar(authentication)).stream().map(StayResponse::from).toList();
  }

  @PostMapping
  @PreAuthorize("hasAnyRole('HOTEL_MANAGER', 'ADMIN')")
  ResponseEntity<StayResponse> register(
      @Valid @RequestBody RegisterStayRequest request, JwtAuthenticationToken authentication) {
    var stay = registerStay.register(request.toCommand(), registrar(authentication));
    var location =
        ServletUriComponentsBuilder.fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(stay.getId())
            .toUri();
    return ResponseEntity.created(location).body(StayResponse.from(stay));
  }

  private static StayRegistrar registrar(JwtAuthenticationToken authentication) {
    var isAdmin =
        authentication.getAuthorities().stream()
            .anyMatch(authority -> ROLE_ADMIN.equals(authority.getAuthority()));
    if (isAdmin) {
      return StayRegistrar.admin();
    }
    return StayRegistrar.managerOf(ManagedHotelClaim.of(authentication.getToken()));
  }
}
