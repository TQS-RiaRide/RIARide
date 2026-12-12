package com.riaride;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.util.List;

// The MQTT message contracts shared with the simulator (contracts/mqtt, RIA-60), copied onto the
// test classpath by the pom. Formats such as uuid and date-time are asserted, not only annotated.
public final class MqttContracts {

  private static final String COMMAND_SCHEMA = "/contracts/mqtt/command.schema.json";
  private static final String TELEMETRY_SCHEMA = "/contracts/mqtt/telemetry.schema.json";

  private static final String FAULT_EVENT_SCHEMA = "/contracts/mqtt/fault-event.schema.json";

  private static final String REGISTRATION_SCHEMA =
      "/contracts/mqtt/vehicle-registration.schema.json";

  private MqttContracts() {}

  // The reasons a registration payload breaks vehicle-registration.schema.json; empty when it
  // follows it (RIA-1143).
  public static List<String> registrationViolations(String payload) {
    return load(REGISTRATION_SCHEMA).validate(payload, InputFormat.JSON).stream()
        .map(Error::getMessage)
        .toList();
  }

  // The reasons a command payload breaks command.schema.json; empty when it follows it.
  public static List<String> commandViolations(String payload) {
    return load(COMMAND_SCHEMA).validate(payload, InputFormat.JSON).stream()
        .map(Error::getMessage)
        .toList();
  }

  // The reasons a telemetry payload breaks telemetry.schema.json; empty when it follows it
  // (RIA-58).
  public static List<String> telemetryViolations(String payload) {
    return load(TELEMETRY_SCHEMA).validate(payload, InputFormat.JSON).stream()
        .map(Error::getMessage)
        .toList();
  }

  // The reasons a fault event payload breaks fault-event.schema.json; empty when it follows it.
  public static List<String> faultEventViolations(String payload) {
    return load(FAULT_EVENT_SCHEMA).validate(payload, InputFormat.JSON).stream()
        .map(Error::getMessage)
        .toList();
  }

  private static Schema load(String resource) {
    try (var schema = MqttContracts.class.getResourceAsStream(resource)) {
      if (schema == null) {
        throw new IllegalStateException(
            resource
                + " is not on the test classpath: it comes from "
                + "contracts/mqtt in the repository (RIA-60)");
      }
      var config = SchemaRegistryConfig.builder().formatAssertionsEnabled(true).build();
      return SchemaRegistry.withDefaultDialect(
              SpecificationVersion.DRAFT_2020_12, registry -> registry.schemaRegistryConfig(config))
          .getSchema(schema);
    } catch (IOException unreadable) {
      throw new IllegalStateException("Could not read " + resource, unreadable);
    }
  }
}
