package com.riaride.fleet.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.MqttContracts;
import com.riaride.TestMosquitto;
import com.riaride.TestcontainersConfiguration;
import com.riaride.fleet.internal.domain.HubKind;
import com.riaride.fleet.internal.domain.VehicleType;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;

// Integration test (Failsafe): a registered bike reaches the simulator's broker once the
// registration is committed, and again at startup (RIA-1143).
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class VehicleRegistrationAnnouncementIT {

  private static final Duration MQTT_DELIVERY = Duration.ofSeconds(10);

  @DynamicPropertySource
  static void mosquitto(DynamicPropertyRegistry registry) {
    TestMosquitto.registerProperties(registry);
  }

  @Autowired private RegisterHubService hubs;

  @Autowired private RegisterVehicleService vehicles;

  @Autowired private VehicleRegistrationAnnouncer announcer;

  @Autowired private JsonMapper json;

  @Requirement("RIA-57")
  @Test
  void shouldAnnounceARegisteredBikeAndAnnounceItAgainAtStartup() {
    var suffix = UUID.randomUUID().toString().substring(0, 8);
    var hub =
        hubs.register(
                new RegisterHubCommand(
                    "Cais " + suffix, HubKind.TOURIST_SPOT, null, 40.64, -8.66, 4))
            .hub();
    var code = "EB-" + suffix;
    var topic = "riaride/vehicles/" + code + "/registration";

    vehicles.register(new RegisterVehicleCommand(hub.getId(), code, VehicleType.E_BIKE));

    await().atMost(MQTT_DELIVERY).until(() -> TestMosquitto.retained(topic).isPresent());
    var payload = TestMosquitto.retained(topic).orElseThrow();
    assertThat(MqttContracts.registrationViolations(payload)).isEmpty();
    assertThat(json.readTree(payload).get("hubId").asString()).isEqualTo(hub.getId().toString());

    TestMosquitto.clearRetained(topic);
    announcer.announceAll();

    await().atMost(MQTT_DELIVERY).until(() -> TestMosquitto.retained(topic).isPresent());
  }
}
