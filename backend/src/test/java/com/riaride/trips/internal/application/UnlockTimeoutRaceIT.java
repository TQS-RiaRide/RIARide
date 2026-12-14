package com.riaride.trips.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.IntegrationTest;
import com.riaride.TestRows;
import com.riaride.telemetry.VehicleCommands;
import com.riaride.telemetry.VehicleUnlocked;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

// Integration test (Failsafe): the unlock timeout (BR13) against the telemetry confirmation, with
// PostgreSQL in Testcontainers (RIA-54). Both write the starting trip under its row lock, so
// whichever commits second sees the other's result: a trip is failed or in use, never both, and the
// bike, the reservation and the pass follow the trip. The trip is requested exactly 30 s before the
// fixed clock, which is the first instant it counts as overdue. A transaction that waits for the
// trip's row is detected in pg_stat_activity (waiting on a lock, on a statement about trip), so
// there is no fixed sleep.
@IntegrationTest
class UnlockTimeoutRaceIT {

  private static final String CODE = "RIA54R-1";
  private static final String KEYCLOAK_ID = "5d9a7c1e-2b3f-4a6d-8e0f-1a2b3c4d5e6f";

  @Autowired private StartTripService startTrip;

  @Autowired private UnlockTimeoutJob unlockTimeoutJob;

  @Autowired private ApplicationEventPublisher events;

  @Autowired private TransactionTemplate transactions;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private VehicleCommands vehicleCommands;

  private UUID tripId;
  private UUID passId;

  @BeforeEach
  void givenAStartingTripThatIsOverdueNow() {
    cleanUp();
    var hubId = TestRows.hotelHub(jdbc, "Marés Centro – RIA-54 race hub", TestRows.MARES_CENTRO);
    var guestId = TestRows.guest(jdbc, "RACE2345", "race.guest@example.test", KEYCLOAK_ID);
    passId = TestRows.pass(jdbc, guestId, "INACTIVE");
    TestRows.vehicle(jdbc, CODE, "AVAILABLE", hubId);
    tripId = startTrip.start(new StartTripCommand(KEYCLOAK_ID, CODE)).getId();
    jdbc.update(
        "update trip set requested_at = requested_at - interval '30 seconds' where id = ?", tripId);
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
    jdbc.update("delete from stay where stay_code = 'RACE2345'");
    jdbc.update("delete from hub where name = 'Marés Centro – RIA-54 race hub'");
  }

  // The timeout job and an unlock emitted in time reach the trip together. Handled at the first
  // instant the trip is overdue, the unlock is too late whichever of the two runs first: one
  // outcome, the trip failed, the bike still reserved and locked again, the pass still inactive.
  @Requirement("RIA-54")
  @Test
  void shouldFailTheTripOnceWhenTheTimeoutJobAndAnInTimeUnlockRace() throws Exception {
    var go = new CountDownLatch(1);
    var job =
        CompletableFuture.supplyAsync(() -> {
          awaitLatch(go);
          return unlockTimeoutJob.failOverdueStarts();
        });
    var unlock =
        CompletableFuture.runAsync(() -> {
          awaitLatch(go);
          events.publishEvent(
              new VehicleUnlocked(CODE, "race-1", FixedClockConfiguration.NOW.minusSeconds(1)));
        });

    go.countDown();
    CompletableFuture.allOf(job, unlock).get(10, TimeUnit.SECONDS);

    assertThat(tripStatus()).isEqualTo("FAILED");
    assertThat(
            jdbc.queryForObject(
                "select started_at from trip where id = ?", Timestamp.class, tripId))
        .isNull();
    assertThat(
            jdbc.queryForObject("select failed_at from trip where id = ?", Timestamp.class, tripId))
        .isEqualTo(Timestamp.from(FixedClockConfiguration.NOW));
    assertThat(vehicleStatus()).isEqualTo("RESERVED");
    assertThat(reservationStatus()).isEqualTo("ACTIVE");
    assertThat(passStatus()).isEqualTo("INACTIVE");
    verify(vehicleCommands, atLeastOnce()).lock(anyString(), anyString());
  }

  // The unlock is confirmed while the job waits for the trip's row: the job checks the trip again
  // under the lock, finds it in use and leaves it alone, so the bike is not locked while ridden.
  @Requirement("RIA-54")
  @Test
  void shouldLeaveTheTripAloneWhenItIsConfirmedWhileTheJobWaitsForItsRow() throws Exception {
    var held = new CountDownLatch(1);
    var jobStarted = new CountDownLatch(1);

    var confirmation =
        CompletableFuture.runAsync(() ->
            transactions.executeWithoutResult(status -> {
              jdbc.queryForObject(
                  "select id from trip where id = ? for update", UUID.class, tripId);
              held.countDown();
              awaitLatch(jobStarted);
              await().atMost(Duration.ofSeconds(5)).until(this::aTransactionWaitsForALock);
              jdbc.update(
                  "update trip set status = 'IN_USE', started_at = ? where id = ?",
                  Timestamp.from(FixedClockConfiguration.NOW),
                  tripId);
            }));
    var job =
        CompletableFuture.supplyAsync(() -> {
          awaitLatch(held);
          jobStarted.countDown();
          return unlockTimeoutJob.failOverdueStarts();
        });
    CompletableFuture.allOf(confirmation, job).get(10, TimeUnit.SECONDS);

    assertThat(job.get()).as("trips the job failed").isZero();
    assertThat(tripStatus()).isEqualTo("IN_USE");
    assertThat(
            jdbc.queryForObject("select failed_at from trip where id = ?", Timestamp.class, tripId))
        .isNull();
    verify(vehicleCommands, never()).lock(anyString(), anyString());
  }

  private String tripStatus() {
    return jdbc.queryForObject("select status from trip where id = ?", String.class, tripId);
  }

  private String vehicleStatus() {
    return jdbc.queryForObject("select status from vehicle where code = ?", String.class, CODE);
  }

  private String reservationStatus() {
    return jdbc.queryForObject(
        "select status from reservation where vehicle_code = ?", String.class, CODE);
  }

  private String passStatus() {
    return jdbc.queryForObject("select status from pass where id = ?", String.class, passId);
  }

  private boolean aTransactionWaitsForALock() {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
            select exists (
              select 1 from pg_stat_activity
              where datname = current_database()
                and pid <> pg_backend_pid()
                and wait_event_type = 'Lock'
                and query ilike '%trip%')
            """,
            Boolean.class));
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
