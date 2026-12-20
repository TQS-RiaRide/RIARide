package com.riaride.security;

import com.riaride.observability.TraceIds;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

// Stateless bearer-token API. Every endpoint needs a valid Keycloak token except health and guest
// sign-up. Modules restrict their endpoints by role with @PreAuthorize, and every endpoint with a
// role also gets the same rule here, so a caller without the role gets 403 before the body, path
// or query is read and converted, and learns nothing about the input rules. RoleAccessMatrixIT
// keeps both in step: it calls every endpoint with every role, and fails on an endpoint it does
// not list.
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
class SecurityConfiguration {

  @Bean
  ProblemDetailsSecurityHandler problemDetailsSecurityHandler(
      JsonMapper json, ObjectProvider<TraceIds> traceIds) {
    return new ProblemDetailsSecurityHandler(json, traceIds);
  }

  // The body is a single chained return so the analyzer can see the chain is stateless and
  // bearer-token only, which is what makes disabling CSRF safe here.
  @Bean
  SecurityFilterChain apiSecurity(
      HttpSecurity http, ProblemDetailsSecurityHandler problems, Environment environment) {
    return http
        // No cookies or sessions, so no CSRF token: requests authenticate with a bearer token only.
        .csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(requests ->
            requests
                // Actuator's management port (RIA-175): health with details, info and the metrics
                // for Prometheus (RIA-123), which scrapes without a token. Compose never publishes
                // it, so only the Compose network reaches it; a backend run with
                // ./mvnw spring-boot:run binds 0.0.0.0, so on a developer machine it is also
                // reachable from the local network.
                .requestMatchers(new ManagementPortRequestMatcher(environment))
                .permitAll()
                // The public port keeps only the bare health status, for the container health
                // checks and the frontend; no other Actuator endpoint answers there.
                .requestMatchers("/actuator/health")
                .permitAll()
                // The API documentation (RIA-107) is public: it lists the endpoints and their
                // roles, never data. Calling an endpoint from Swagger UI still needs a token.
                .requestMatchers(
                    "/api/v1/docs",
                    "/api/v1/docs/**",
                    "/api/v1/docs.yaml",
                    "/api/v1/swagger-ui.html",
                    "/api/v1/swagger-ui/**")
                .permitAll()
                // Guest sign-up (RIA-51): the guest has no account, and so no token, yet.
                .requestMatchers(HttpMethod.POST, "/api/v1/guests")
                .permitAll()
                // A returning guest's own stay (RIA-1142): guests only.
                .requestMatchers(HttpMethod.GET, "/api/v1/guests/me/stay")
                .hasRole("GUEST")
                .requestMatchers(HttpMethod.POST, "/api/v1/guests/me/stays")
                .hasRole("GUEST")
                // Stay registration (RIA-50): hotel managers and admins only.
                .requestMatchers(HttpMethod.POST, "/api/v1/stays")
                .hasAnyRole("HOTEL_MANAGER", "ADMIN")
                // The stays that have not ended (RIA-1106), for the backoffice.
                .requestMatchers(HttpMethod.GET, "/api/v1/stays")
                .hasAnyRole("HOTEL_MANAGER", "ADMIN")
                // Early check-out and cancellation of a stay (RIA-1147).
                .requestMatchers(
                    HttpMethod.POST, "/api/v1/stays/*/check-out", "/api/v1/stays/*/cancel")
                .hasAnyRole("HOTEL_MANAGER", "ADMIN")
                // Vehicles at a hub (RIA-53, RIA-59): guests choose a bike, operators and admins
                // follow the fleet.
                .requestMatchers(HttpMethod.GET, "/api/v1/hubs/*/vehicles")
                .hasAnyRole("GUEST", "OPERATOR", "ADMIN")
                // The whole fleet, bikes at no hub included (RIA-1139): operators and admins only.
                .requestMatchers(HttpMethod.GET, "/api/v1/vehicles")
                .hasAnyRole("OPERATOR", "ADMIN")
                // Hub registration (RIA-56): operators and admins only.
                .requestMatchers(HttpMethod.POST, "/api/v1/hubs")
                .hasAnyRole("OPERATOR", "ADMIN")
                // Renaming, moving and removing a hub (RIA-1149): operators and admins. One path
                // segment only, so the capacity of a hub keeps its own rule below.
                .requestMatchers(HttpMethod.PUT, "/api/v1/hubs/*")
                .hasAnyRole("OPERATOR", "ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/v1/hubs/*")
                .hasAnyRole("OPERATOR", "ADMIN")
                // Editing and deleting a suggested route (RIA-1149): hotel managers and admins.
                .requestMatchers(HttpMethod.PUT, "/api/v1/routes/*")
                .hasAnyRole("HOTEL_MANAGER", "ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/v1/routes/*")
                .hasAnyRole("HOTEL_MANAGER", "ADMIN")
                // Rules of use (RIA-96): hotel managers and admins set the hub capacity and the
                // maximum trip duration.
                .requestMatchers(HttpMethod.PUT, "/api/v1/hubs/*/capacity")
                .hasAnyRole("HOTEL_MANAGER", "ADMIN")
                .requestMatchers("/api/v1/usage-rules", "/api/v1/usage-rules/**")
                .hasAnyRole("HOTEL_MANAGER", "ADMIN")
                // The base pass prices (RIA-121): public, as the landing page shows them before
                // login; hotel managers and admins change them.
                .requestMatchers(HttpMethod.GET, "/api/v1/pass-prices")
                .permitAll()
                .requestMatchers(HttpMethod.PUT, "/api/v1/pass-prices/*")
                .hasAnyRole("HOTEL_MANAGER", "ADMIN")
                // The GBFS feed (RIA-1116): public, as GBFS feeds are, with no personal data.
                .requestMatchers(HttpMethod.GET, "/api/v1/gbfs/*.json")
                .permitAll()
                // Service KPIs (RIA-122): hotel managers see their hotel's, admins every hotel's.
                .requestMatchers(HttpMethod.GET, "/api/v1/kpis")
                .hasAnyRole("HOTEL_MANAGER", "ADMIN")
                // Technical metrics (RIA-123): the same roles.
                .requestMatchers(HttpMethod.GET, "/api/v1/tech-metrics")
                .hasAnyRole("HOTEL_MANAGER", "ADMIN")
                // Suggested routes (RIA-115, RIA-116): hotel managers and admins publish them;
                // guests, hotel managers and admins read them.
                .requestMatchers(HttpMethod.POST, "/api/v1/routes")
                .hasAnyRole("HOTEL_MANAGER", "ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/v1/routes", "/api/v1/routes/*")
                .hasAnyRole("GUEST", "HOTEL_MANAGER", "ADMIN")
                // The hub list (RIA-107): every platform role.
                .requestMatchers(HttpMethod.GET, "/api/v1/hubs")
                .hasAnyRole("GUEST", "OPERATOR", "TECHNICIAN", "HOTEL_MANAGER", "ADMIN")
                // Vehicle registration at a hub (RIA-57): operators and admins only.
                .requestMatchers(HttpMethod.POST, "/api/v1/hubs/*/vehicles")
                .hasAnyRole("OPERATOR", "ADMIN")
                // Opening a maintenance ticket (RIA-92): operators and admins only.
                .requestMatchers(HttpMethod.POST, "/api/v1/tickets")
                .hasAnyRole("OPERATOR", "ADMIN")
                // Assigning a ticket to a technician (RIA-93): operators and admins only.
                .requestMatchers(HttpMethod.PUT, "/api/v1/tickets/*/technician")
                .hasAnyRole("OPERATOR", "ADMIN")
                // Closing a ticket after the repair (RIA-94) or recording a battery swap
                // (RIA-3822): technicians only; the service checks that the caller is the
                // ticket's technician.
                .requestMatchers(HttpMethod.POST, "/api/v1/tickets/*/close")
                .hasRole("TECHNICIAN")
                .requestMatchers(HttpMethod.POST, "/api/v1/tickets/*/battery-swap")
                .hasRole("TECHNICIAN")
                // The tickets page's list of open tickets with their out-of-SLA mark (RIA-95):
                // operators and admins only. An exact path, so it never matches
                // GET /api/v1/tickets/*.
                .requestMatchers(HttpMethod.GET, "/api/v1/tickets")
                .hasAnyRole("OPERATOR", "ADMIN")
                // The fleet dashboard (RIA-120), which reuses the open tickets: operators and
                // admins only.
                .requestMatchers(HttpMethod.GET, "/api/v1/fleet-dashboard")
                .hasAnyRole("OPERATOR", "ADMIN")
                // A technician's own open tickets (RIA-93). Must stay before any later rule for
                // GET /api/v1/tickets/*, which would also match this path.
                .requestMatchers(HttpMethod.GET, "/api/v1/tickets/assigned-to-me")
                .hasRole("TECHNICIAN")
                // Closed tickets (RIA-1145): every one for operators and admins, and their own
                // for technicians.
                .requestMatchers(HttpMethod.GET, "/api/v1/tickets/closed")
                .hasAnyRole("OPERATOR", "ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/v1/tickets/assigned-to-me/closed")
                .hasRole("TECHNICIAN")
                // The technicians an operator can give a ticket to (RIA-93).
                .requestMatchers(HttpMethod.GET, "/api/v1/technicians")
                .hasAnyRole("OPERATOR", "ADMIN")
                // Account administration (RIA-113): admins only.
                .requestMatchers("/api/v1/admin/**")
                .hasRole("ADMIN")
                // Buying a pass (RIA-52): guests only.
                .requestMatchers(HttpMethod.POST, "/api/v1/passes")
                .hasRole("GUEST")
                // The guest's current pass and their trips (RIA-107).
                .requestMatchers(HttpMethod.GET, "/api/v1/passes/current")
                .hasRole("GUEST")
                .requestMatchers(HttpMethod.GET, "/api/v1/trips")
                .hasRole("GUEST")
                // Activating, deactivating or retiring a bike (RIA-91): operators and admins only.
                .requestMatchers(HttpMethod.PUT, "/api/v1/vehicles/*/status")
                .hasAnyRole("OPERATOR", "ADMIN")
                // Moving a docked bike to another hub (RIA-133): operators and admins only.
                .requestMatchers(HttpMethod.PUT, "/api/v1/vehicles/*/hub")
                .hasAnyRole("OPERATOR", "ADMIN")
                // Starting a trip and reading it (RIA-54): guests only.
                .requestMatchers(HttpMethod.POST, "/api/v1/trips")
                .hasRole("GUEST")
                .requestMatchers(HttpMethod.GET, "/api/v1/trips/*")
                .hasRole("GUEST")
                // Ending a trip at a hub (RIA-55): guests only.
                .requestMatchers(HttpMethod.POST, "/api/v1/trips/*/end")
                .hasRole("GUEST")
                // Reporting a problem with the bike of a trip (RIA-133): guests only.
                .requestMatchers(HttpMethod.POST, "/api/v1/trips/*/problem")
                .hasRole("GUEST")
                // Booking a bike in advance and reading the booking (RIA-90): guests only.
                .requestMatchers(HttpMethod.POST, "/api/v1/reservations")
                .hasRole("GUEST")
                .requestMatchers(HttpMethod.GET, "/api/v1/reservations/*")
                .hasRole("GUEST")
                .anyRequest()
                .authenticated())
        .oauth2ResourceServer(resourceServer ->
            resourceServer
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                .authenticationEntryPoint(problems)
                .accessDeniedHandler(problems))
        .exceptionHandling(exceptions ->
            exceptions.authenticationEntryPoint(problems).accessDeniedHandler(problems))
        .build();
  }

  private static JwtAuthenticationConverter jwtAuthenticationConverter() {
    var converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(new KeycloakRealmRoleConverter());
    return converter;
  }
}
