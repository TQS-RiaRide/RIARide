package com.riaride.trips.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.IntegrationTest;
import com.riaride.TestRows;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// Integration test (Failsafe): the expiry of a booking's 15-minute hold (BR11) against the guest
// starting a trip on the same bike at that very instant, with PostgreSQL in Testcontainers
// (RIA-54). The hold's failed start left it active and it expires exactly now. Whichever of the
// expiry job and the start gets the reservation's row first, the other waits and checks again, so
// the bike ends up reserved once, for one new hold, with no deadlock (both lock the reservation,
// then the bike). Repeated, because the order of the two threads is not under the test's control.
@IntegrationTest
class ReservationExpiryRaceIT {

  private static final String CODE = "RIA54E-1";
  private static final String KEYCLOAK_ID = "4c8b6d0f-1a2e-4b5c-9d7e-0f1a2b3c4d5e";
  private static final String HUB_NAME = "Marés Centro – RIA-54 expiry race hub";

  @Autowired private StartTripService startTrip;

  @Autowired private ReservationExpiryJob expiryJob;

  @Autowired private JdbcTemplate jdbc;

  private UUID passId;

  @BeforeEach
  void givenAHeldBikeWhoseHoldEndsNow() {
    cleanUp();
    var hubId = TestRows.hotelHub(jdbc, HUB_NAME, TestRows.MARES_CENTRO);
    var guestId = TestRows.guest(jdbc, "EXPR2345", "expiry.guest@example.test", KEYCLOAK_ID);
    passId = TestRows.pass(jdbc, guestId, "INACTIVE");
    TestRows.vehicle(jdbc, CODE, "AVAILABLE", hubId);
    startTrip.start(new StartTripCommand(KEYCLOAK_ID, CODE));
    jdbc.update("update trip set status = 'FAILED', failed_at = requested_at");
    jdbc.update(
        "update reservation set expires_at = ? where vehicle_code = ?",
        Timestamp.from(FixedClockConfiguration.NOW),
        CODE);
  }

  @AfterEach
  void cleanUp() {
    jdbc.update("delete from trip where vehicle_code = ?", CODE);
    jdbc.update("delete from reservation where vehicle_code = ?", CODE);
    jdbc.update("delete from vehicle where code = ?", CODE);
    jdbc.update(
        "delete from pass where guest_id in (select id from guest where keycloak_id = ?)",
        KEYCLOAK_ID);
    jdbc.update("delete from guest where keycloak_id = ?", KEYCLOAK_ID);
    jdbc.update("delete from stay where stay_code = 'EXPR2345'");
    jdbc.update("delete from hub where name = ?", HUB_NAME);
  }

  @Requirement("RIA-54")
  @RepeatedTest(10)
  void shouldHoldTheBikeOnceWhenTheExpiryJobAndAStartReachTheHoldTogether() throws Exception {
    var go = new CountDownLatch(1);
    var job =
        CompletableFuture.supplyAsync(() -> {
          awaitLatch(go);
          return expiryJob.expireOverdue();
        });
    var start =
        CompletableFuture.supplyAsync(() -> {
          awaitLatch(go);
          return startTrip.start(new StartTripCommand(KEYCLOAK_ID, CODE));
        });

    go.countDown();
    CompletableFuture.allOf(job, start).get(10, TimeUnit.SECONDS);

    assertThat(job.get()).as("holds the job expired").isBetween(0, 1);
    assertThat(start.get().getStatus().name()).isEqualTo("STARTING");
    assertThat(reservationStatuses()).containsExactlyInAnyOrder("EXPIRED", "ACTIVE");
    assertThat(vehicleStatus()).isEqualTo("RESERVED");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from trip where pass_id = ? and status = 'STARTING'",
                Integer.class,
                passId))
        .isEqualTo(1);
  }

  private List<String> reservationStatuses() {
    return jdbc.queryForList(
        "select status from reservation where vehicle_code = ?", String.class, CODE);
  }

  private String vehicleStatus() {
    return jdbc.queryForObject("select status from vehicle where code = ?", String.class, CODE);
  }

  private static void awaitLatch(CountDownLatch latch) {
    try {
      if (!latch.await(5, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Timed out waiting for the other thread");
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }
}
