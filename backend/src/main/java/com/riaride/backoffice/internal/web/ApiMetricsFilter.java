package com.riaride.backoffice.internal.web;

import com.riaride.backoffice.internal.application.ServiceMetrics;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

// Times every API request, first in the chain so the time includes security (RIA-123). A request
// that ends in an exception counts as a server error.
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class ApiMetricsFilter extends OncePerRequestFilter {

  private static final String API_PREFIX = "/api/v1/";

  private final ServiceMetrics metrics;

  ApiMetricsFilter(ServiceMetrics metrics) {
    this.metrics = metrics;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !request.getRequestURI().startsWith(API_PREFIX);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    var start = System.nanoTime();
    var status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
    try {
      chain.doFilter(request, response);
      status = response.getStatus();
    } finally {
      metrics.recordRequest(Duration.ofNanos(System.nanoTime() - start), status);
    }
  }
}
