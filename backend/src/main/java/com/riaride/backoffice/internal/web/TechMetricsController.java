package com.riaride.backoffice.internal.web;

import com.riaride.backoffice.internal.application.ServiceMetrics;
import com.riaride.backoffice.internal.application.TechMetrics;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// The technical metrics (RIA-123): API latency, error rate and telemetry lag, for hotel managers
// and admins. SecurityConfiguration also restricts GET /api/v1/tech-metrics to these roles.
@RestController
@RequestMapping("/api/v1/tech-metrics")
class TechMetricsController {

  private final ServiceMetrics metrics;

  TechMetricsController(ServiceMetrics metrics) {
    this.metrics = metrics;
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('HOTEL_MANAGER', 'ADMIN')")
  TechMetrics techMetrics() {
    return metrics.snapshot();
  }
}
