package com.riaride.backoffice.internal.web;

import com.riaride.backoffice.internal.application.KpiService;
import com.riaride.backoffice.internal.application.KpiViewer;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// The service KPIs (RIA-122, story 8.3): a hotel manager sees their hotel's, an admin every
// hotel's.
// SecurityConfiguration also restricts GET /api/v1/kpis to these roles.
@RestController
@RequestMapping("/api/v1/kpis")
class KpiController {

  private static final Logger log = LoggerFactory.getLogger(KpiController.class);

  private static final String ROLE_ADMIN = "ROLE_ADMIN";
  private static final String HOTEL_ID_CLAIM = "hotel_id";
  private static final Pattern MONTH = Pattern.compile("\\d{4}-\\d{2}");

  private final KpiService kpis;

  KpiController(KpiService kpis) {
    this.kpis = kpis;
  }

  // month: YYYY-MM, the current month or a past one; last month when left out.
  @GetMapping
  @PreAuthorize("hasAnyRole('HOTEL_MANAGER', 'ADMIN')")
  KpiResponse kpis(
      @RequestParam(required = false) String month, JwtAuthenticationToken authentication) {
    return KpiResponse.from(kpis.kpis(viewer(authentication), parse(month)));
  }

  private static YearMonth parse(String month) {
    if (month == null) {
      return null;
    }
    if (!MONTH.matcher(month).matches()) {
      throw new InvalidMonthException();
    }
    try {
      return YearMonth.parse(month);
    } catch (DateTimeParseException invalid) {
      throw new InvalidMonthException();
    }
  }

  private static KpiViewer viewer(JwtAuthenticationToken authentication) {
    var isAdmin =
        authentication.getAuthorities().stream()
            .anyMatch(authority -> ROLE_ADMIN.equals(authority.getAuthority()));
    return isAdmin
        ? KpiViewer.admin()
        : KpiViewer.managerOf(managedHotel(authentication.getToken()));
  }

  // As for stays and hub capacity: a manager without a valid hotel_id in the token sees no hotel.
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
