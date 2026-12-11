package com.riaride.backoffice.internal.web;

import com.riaride.accounts.GuestDirectory;
import com.riaride.backoffice.internal.application.ChangeRouteService;
import com.riaride.backoffice.internal.application.PublishRouteCommand;
import com.riaride.backoffice.internal.application.PublishRouteService;
import com.riaride.backoffice.internal.application.RoutePublisher;
import com.riaride.backoffice.internal.application.RouteQueryService;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

// Suggested routes (RIA-115, RIA-116, RIA-1149). Hotel managers publish, edit and delete routes of
// their own hotel and admins of any hotel; guests, hotel managers and admins read them.
// SecurityConfiguration applies
// the same roles, so another role gets 403 before the body is read.
@RestController
@RequestMapping("/api/v1/routes")
class RouteController {

  private static final Logger log = LoggerFactory.getLogger(RouteController.class);

  private static final String ROLE_ADMIN = "ROLE_ADMIN";
  private static final String ROLE_GUEST = "ROLE_GUEST";
  private static final String HOTEL_ID_CLAIM = "hotel_id";

  private final PublishRouteService publish;
  private final RouteQueryService query;
  private final ChangeRouteService changes;
  private final GuestDirectory guests;

  RouteController(
      PublishRouteService publish,
      RouteQueryService query,
      ChangeRouteService changes,
      GuestDirectory guests) {
    this.publish = publish;
    this.changes = changes;
    this.query = query;
    this.guests = guests;
  }

  @PostMapping
  @PreAuthorize("hasAnyRole('HOTEL_MANAGER', 'ADMIN')")
  ResponseEntity<RouteResponse> publish(
      @RequestBody PublishRouteRequest request, JwtAuthenticationToken authentication) {
    var route =
        publish.publish(
            new PublishRouteCommand(request.name(), request.hubIds()), publisher(authentication));
    var location =
        ServletUriComponentsBuilder.fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(route.id())
            .toUri();
    return ResponseEntity.created(location).body(RouteResponse.from(route));
  }

  // A guest sees the routes from the hotel of their stay first.
  @GetMapping
  @PreAuthorize("hasAnyRole('GUEST', 'HOTEL_MANAGER', 'ADMIN')")
  List<RouteResponse> routes(JwtAuthenticationToken authentication) {
    var preferredHotel =
        has(authentication, ROLE_GUEST)
            ? guests.findStayHotelId(authentication.getToken().getSubject()).orElse(null)
            : null;
    return query.routes(preferredHotel).stream().map(RouteResponse::from).toList();
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAnyRole('GUEST', 'HOTEL_MANAGER', 'ADMIN')")
  RouteResponse route(@PathVariable UUID id) {
    return RouteResponse.from(query.route(id));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAnyRole('HOTEL_MANAGER', 'ADMIN')")
  RouteResponse change(
      @PathVariable UUID id,
      @RequestBody PublishRouteRequest request,
      JwtAuthenticationToken authentication) {
    return RouteResponse.from(
        changes.change(
            id,
            new PublishRouteCommand(request.name(), request.hubIds()),
            publisher(authentication)));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAnyRole('HOTEL_MANAGER', 'ADMIN')")
  ResponseEntity<Void> remove(@PathVariable UUID id, JwtAuthenticationToken authentication) {
    changes.remove(id, publisher(authentication));
    return ResponseEntity.noContent().build();
  }

  private static boolean has(JwtAuthenticationToken authentication, String role) {
    return authentication.getAuthorities().stream()
        .anyMatch(authority -> role.equals(authority.getAuthority()));
  }

  private static RoutePublisher publisher(JwtAuthenticationToken authentication) {
    if (has(authentication, ROLE_ADMIN)) {
      return RoutePublisher.admin();
    }
    // As for stays and hub capacity: a manager without a valid hotel_id manages no hotel.
    var hotelId = authentication.getToken().getClaimAsString(HOTEL_ID_CLAIM);
    if (hotelId == null) {
      return RoutePublisher.managerOf(null);
    }
    try {
      return RoutePublisher.managerOf(UUID.fromString(hotelId));
    } catch (IllegalArgumentException invalid) {
      // The claim value is not logged; a misconfigured Keycloak user is the likely cause.
      log.warn("A hotel manager's token has a hotel_id claim that is not a UUID");
      return RoutePublisher.managerOf(null);
    }
  }
}
