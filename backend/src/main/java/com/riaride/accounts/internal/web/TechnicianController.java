package com.riaride.accounts.internal.web;

import com.riaride.accounts.TechnicianDirectory;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// The technicians an operator or admin can give a maintenance ticket to (RIA-93), read from
// Keycloak on every call, ordered by name.
@RestController
@RequestMapping("/api/v1/technicians")
class TechnicianController {

  private final TechnicianDirectory technicians;

  TechnicianController(TechnicianDirectory technicians) {
    this.technicians = technicians;
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN')")
  List<TechnicianResponse> technicians() {
    return technicians.technicians().stream().map(TechnicianResponse::from).toList();
  }
}
