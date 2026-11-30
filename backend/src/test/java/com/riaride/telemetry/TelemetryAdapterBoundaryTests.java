package com.riaride.telemetry;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): the platform reads the simulator only through the telemetry port, and only
// the MQTT adapter knows MQTT (guidelines 4.4). Replacing the simulator then means replacing
// telemetry.internal.mqtt, with no change elsewhere. ModularityTests checks the boundaries between
// modules; these rules check the boundary inside this one.
class TelemetryAdapterBoundaryTests {

  private static final String MQTT_ADAPTER = "com.riaride.telemetry.internal.mqtt..";

  private static final JavaClasses CLASSES =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("com.riaride");

  @Test
  void onlyTheMqttAdapterUsesPaho() {
    noClasses()
        .that()
        .resideOutsideOfPackage(MQTT_ADAPTER)
        .should()
        .dependOnClassesThat()
        .resideInAPackage("org.eclipse.paho..")
        .check(CLASSES);
  }

  @Test
  void theCoreDoesNotKnowTheAdapter() {
    noClasses()
        .that()
        .resideInAnyPackage("com.riaride.telemetry", "com.riaride.telemetry.internal.application..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage(MQTT_ADAPTER)
        .check(CLASSES);
  }
}
