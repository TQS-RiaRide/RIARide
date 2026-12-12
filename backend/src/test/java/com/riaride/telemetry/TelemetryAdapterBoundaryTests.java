package com.riaride.telemetry;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

// Unit test (Surefire): the platform reads the simulator only through the telemetry port, and only
// the MQTT adapter knows MQTT (guidelines 4.4). Replacing the simulator then means replacing
// telemetry.internal.mqtt, with no change elsewhere. ModularityTests checks the boundaries between
// modules; these rules check the boundary inside this one.
class TelemetryAdapterBoundaryTests {

  private static final String MQTT_ADAPTER_PACKAGE = "com.riaride.telemetry.internal.mqtt";
  private static final String MQTT_ADAPTER = MQTT_ADAPTER_PACKAGE + "..";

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

  // The adapter hands readings to TelemetryReceiver; the port publishes the module's events, so a
  // replacement adapter cannot forget or change a business rule such as the UNLOCKED confirmation.
  @Test
  void theMqttAdapterPublishesNoEventsItself() {
    noClasses()
        .that()
        .resideInAPackage(MQTT_ADAPTER)
        .should()
        .dependOnClassesThat()
        .belongToAnyOf(
            ApplicationEventPublisher.class, VehicleTelemetryReceived.class, VehicleUnlocked.class)
        .check(CLASSES);
  }

  // The simulator's topics and payloads live in the adapter's mapper and command message only.
  @Test
  void onlyTheMqttAdapterKnowsTheSimulatorMessageFormats() {
    noClasses()
        .that()
        .resideOutsideOfPackage(MQTT_ADAPTER)
        .should()
        .dependOnClassesThat()
        .haveFullyQualifiedName(MQTT_ADAPTER_PACKAGE + ".TelemetryMessageMapper")
        .orShould()
        .dependOnClassesThat()
        .haveFullyQualifiedName(MQTT_ADAPTER_PACKAGE + ".VehicleCommandMessage")
        .orShould()
        .dependOnClassesThat()
        .haveFullyQualifiedName(MQTT_ADAPTER_PACKAGE + ".VehicleRegistrationMessage")
        .check(CLASSES);
  }
}
