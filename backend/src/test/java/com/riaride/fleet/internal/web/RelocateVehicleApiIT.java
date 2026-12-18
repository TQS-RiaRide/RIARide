package com.riaride.fleet.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// Integration test (Failsafe): PUT /api/v1/vehicles/{id}/hub (RIA-133) through the real security
// filter chain, with PostgreSQL in Testcontainers and only the JwtDecoder replaced. An operator
// moves an available bike, or one in maintenance, to a hub with a free slot (BR10); a full hub, a
// reserved bike and unknown ids are refused and leave the bike where it was. Two moves to the last
// slot are settled by the hub row lock: one takes it, the other gets 409.
@IntegrationTest
class RelocateVehicleApiIT {

  private static final UUID CENTRO = UUID.fromString("00000000-0000-0000-0000-00000000a133");
  private static final UUID PRAIA = UUID.fromString("00000000-0000-0000-0000-00000000a134");

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private JwtDecoder jwtDecoder;

  @BeforeEach
  void seedHubs() {
    clean();
    hub(CENTRO, "Centro – RIA-133 test hub", 10);
    hub(PRAIA, "Praia – RIA-133 test hub", 2);
    for (var role : List.of("GUEST", "OPERATOR", "ADMIN", "HOTEL_MANAGER", "TECHNICIAN")) {
      when(jwtDecoder.decode(role)).thenReturn(jwt(role));
    }
  }

  @AfterEach
  void clean() {
    jdbc.update("delete from vehicle where code like 'RIA133-%'");
    jdbc.update("delete from hub where id in (?, ?)", CENTRO, PRAIA);
  }

  private void hub(UUID id, String name, int capacity) {
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, ?, 'TOURIST_SPOT', null, 40.6443, -8.6455, ?)
        """,
        id,
        name,
        capacity);
  }

  private static Jwt jwt(String role) {
    return Jwt.withTokenValue(role)
        .header("alg", "RS256")
        .subject(UUID.randomUUID().toString())
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(300))
        .claim("realm_access", Map.of("roles", List.of(role)))
        .build();
  }

  private UUID bike(String code, String status, UUID hubId) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, ?, 'E_BIKE', ?, ?, 80)
        """,
        id,
        "RIA133-" + code,
        status,
        hubId);
    return id;
  }

  private ResultActions relocate(String role, Object vehicleId, Object hubId) throws Exception {
    return mvc.perform(
        put("/api/v1/vehicles/{id}/hub", vehicleId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + role)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"hubId\": \"" + hubId + "\"}"));
  }

  private UUID hubOf(UUID vehicleId) {
    return jdbc.queryForObject("select hub_id from vehicle where id = ?", UUID.class, vehicleId);
  }

  @Requirement("RIA-133")
  @Test
  void shouldMoveAnAvailableBikeToAHubWithAFreeSlot() throws Exception {
    var bike = bike("A1", "AVAILABLE", CENTRO);

    relocate("OPERATOR", bike, PRAIA)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hubId").value(PRAIA.toString()))
        .andExpect(jsonPath("$.status").value("AVAILABLE"));

    assertThat(hubOf(bike)).isEqualTo(PRAIA);
  }

  @Requirement("RIA-133")
  @Test
  void shouldMoveABikeInMaintenanceAndKeepItInMaintenance() throws Exception {
    var bike = bike("M1", "MAINTENANCE", CENTRO);

    relocate("ADMIN", bike, PRAIA).andExpect(status().isOk());

    assertThat(hubOf(bike)).isEqualTo(PRAIA);
    assertThat(jdbc.queryForObject("select status from vehicle where id = ?", String.class, bike))
        .isEqualTo("MAINTENANCE");
  }

  @Requirement("RIA-133")
  @Test
  void shouldAnswerOkAndChangeNothingForTheBikesOwnHub() throws Exception {
    var bike = bike("S1", "AVAILABLE", CENTRO);

    relocate("OPERATOR", bike, CENTRO).andExpect(status().isOk());

    assertThat(hubOf(bike)).isEqualTo(CENTRO);
  }

  @Requirement("RIA-133")
  @Test
  void shouldRefuseAFullHubWith409AndLeaveTheBikeWhereItIs() throws Exception {
    bike("F1", "AVAILABLE", PRAIA);
    bike("F2", "AVAILABLE", PRAIA);
    var bike = bike("A2", "AVAILABLE", CENTRO);

    relocate("OPERATOR", bike, PRAIA)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.title").value("Hub full"));

    assertThat(hubOf(bike)).isEqualTo(CENTRO);
  }

  @Requirement("RIA-133")
  @Test
  void shouldRefuseAReservedBikeWith409() throws Exception {
    var bike = bike("R1", "RESERVED", CENTRO);

    relocate("OPERATOR", bike, PRAIA)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.title").value("Bike cannot be moved"));

    assertThat(hubOf(bike)).isEqualTo(CENTRO);
  }

  @Requirement("RIA-133")
  @Test
  void shouldAnswer404ForAnUnknownBikeAndAnUnknownHub() throws Exception {
    var bike = bike("A3", "AVAILABLE", CENTRO);

    relocate("OPERATOR", UUID.randomUUID(), PRAIA)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.title").value("Vehicle not found"));
    relocate("OPERATOR", bike, UUID.randomUUID())
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.title").value("Hub not found"));

    assertThat(hubOf(bike)).isEqualTo(CENTRO);
  }

  @Requirement("RIA-133")
  @Test
  void shouldRefuseEveryOtherRoleWith403() throws Exception {
    var bike = bike("A4", "AVAILABLE", CENTRO);

    for (var role : List.of("GUEST", "HOTEL_MANAGER", "TECHNICIAN")) {
      relocate(role, bike, PRAIA).andExpect(status().isForbidden());
    }

    assertThat(hubOf(bike)).isEqualTo(CENTRO);
  }

  // Two moves to the last slot: the hub row lock lets one in and the other sees it full.
  @Requirement("RIA-133")
  @Test
  void shouldLetOnlyOneOfTwoMovesTakeTheLastSlot() throws Exception {
    bike("L1", "AVAILABLE", PRAIA);
    var first = bike("C1", "AVAILABLE", CENTRO);
    var second = bike("C2", "AVAILABLE", CENTRO);
    var start = new CountDownLatch(1);
    var pool = Executors.newFixedThreadPool(2);
    try {
      Callable<Integer> moveFirst = () -> run(start, first);
      Callable<Integer> moveSecond = () -> run(start, second);
      var a = pool.submit(moveFirst);
      var b = pool.submit(moveSecond);
      start.countDown();

      assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder(200, 409);
    } finally {
      pool.shutdownNow();
    }
    assertThat(
            jdbc.queryForObject(
                "select count(*) from vehicle where hub_id = ?", Integer.class, PRAIA))
        .isEqualTo(2);
  }

  private int run(CountDownLatch start, UUID bike) throws Exception {
    start.await();
    return relocate("OPERATOR", bike, PRAIA).andReturn().getResponse().getStatus();
  }
}
