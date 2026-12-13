package com.riaride.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.env.Environment;
import org.springframework.security.web.util.matcher.RequestMatcher;

// A request that arrived on Actuator's management port (RIA-175). Spring Boot publishes the port
// as local.management.port once that server has started, which also covers a random port in the
// tests; without a separate management server (MockMvc tests) nothing matches. The port is the
// server socket's, so a client cannot claim it with a header.
final class ManagementPortRequestMatcher implements RequestMatcher {

  static final String LOCAL_MANAGEMENT_PORT = "local.management.port";

  private final Environment environment;

  ManagementPortRequestMatcher(Environment environment) {
    this.environment = environment;
  }

  @Override
  public boolean matches(HttpServletRequest request) {
    var port = environment.getProperty(LOCAL_MANAGEMENT_PORT, Integer.class);
    return port != null && port > 0 && request.getLocalPort() == port;
  }
}
