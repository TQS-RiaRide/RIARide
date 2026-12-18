package com.riaride.accounts.internal.web;

import com.riaride.accounts.internal.application.AddStayService;
import com.riaride.accounts.internal.application.CurrentStay;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

// The logged-in guest's own stay (RIA-1142). The account is always the token's subject, never one
// named by the request.
@RestController
@RequestMapping("/api/v1/guests/me")
@PreAuthorize("hasRole('GUEST')")
class GuestStayController {

  private final AddStayService stays;

  GuestStayController(AddStayService stays) {
    this.stays = stays;
  }

  @GetMapping("/stay")
  CurrentStay currentStay(JwtAuthenticationToken authentication) {
    return stays.currentStay(authentication.getToken().getSubject());
  }

  @PostMapping("/stays")
  ResponseEntity<CurrentStay> addStay(
      JwtAuthenticationToken authentication, @Valid @RequestBody AddStayRequest request) {
    var stay = stays.addStay(authentication.getToken().getSubject(), request.stayCode());
    var location =
        ServletUriComponentsBuilder.fromCurrentContextPath()
            .path("/api/v1/guests/me/stay")
            .build()
            .toUri();
    return ResponseEntity.created(location).body(stay);
  }
}
