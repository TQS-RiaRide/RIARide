package com.riaride;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

// Unit test (Surefire): checks module boundaries without starting Spring.
// Fails on a dependency cycle or on access to another module's internal packages. It also checks
// that the modules are detected, so a moved application class cannot make it pass with none.
class ModularityTests {

  private static final ApplicationModules MODULES = ApplicationModules.of(RiaRideApplication.class);

  @Test
  void detectsTheApplicationModules() {
    assertThat(MODULES.stream().map(ApplicationModule::getIdentifier).map(Object::toString))
        .contains(
            "accounts",
            "backoffice",
            "fleet",
            "maintenance",
            "observability",
            "passes",
            "payments",
            "security",
            "telemetry",
            "trips");
  }

  @Test
  void verifiesModuleStructure() {
    MODULES.verify();
  }
}
