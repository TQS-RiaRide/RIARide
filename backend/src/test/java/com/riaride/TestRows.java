package com.riaride;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Inserts the rows an integration test needs with plain SQL, so a test of one module does not
// depend on another module's domain classes. Synthetic data only.
public final class TestRows {

  public static final String MARES_CENTRO = "00000000-0000-0000-0000-000000000001";

  private TestRows() {}

  // stayCode: 8 characters, unique per test.
  public static UUID stay(JdbcTemplate jdbc, String stayCode) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into stay (id, hotel_id, guest_name, stay_code, check_in, check_out, status)
        values (?, ?::uuid, 'Rita Almeida', ?, date '2026-11-28', date '2026-12-02', 'ACTIVE')
        """,
        id,
        MARES_CENTRO,
        stayCode);
    return id;
  }

  public static UUID guest(JdbcTemplate jdbc, String stayCode, String email) {
    return guest(jdbc, stayCode, email, UUID.randomUUID().toString());
  }

  // keycloakId: the token subject the guest signs in with.
  public static UUID guest(JdbcTemplate jdbc, String stayCode, String email, String keycloakId) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into guest (id, keycloak_id, stay_id, email, locale)
        values (?, ?, ?, ?, 'pt')
        """,
        id,
        keycloakId,
        stay(jdbc, stayCode),
        email);
    return id;
  }

  // stay_ends_at: the end of the guest's check-out day in Vila Ria, as a purchase stores it (V9).
  public static UUID pass(JdbcTemplate jdbc, UUID guestId, String status) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into pass (id, guest_id, pass_type, status, price_cents, deposit_cents,
          deposit_status,
                          stay_ends_at)
        select ?, g.id, 'STAY', ?, 4000, 5000, 'HELD',
               (s.check_out + 1)::timestamp at time zone 'Europe/Lisbon'
        from guest g
        join stay s on s.id = g.stay_id
        where g.id = ?
        """,
        id,
        status,
        guestId);
    return id;
  }

  public static UUID touristSpot(JdbcTemplate jdbc, String name, int capacity) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into hub (id, name, kind, latitude, longitude, capacity)
        values (?, ?, 'TOURIST_SPOT', 40.64, -8.65, ?)
        """,
        id,
        name,
        capacity);
    return id;
  }

  // hubId null: the vehicle is being ridden.
  public static UUID vehicle(JdbcTemplate jdbc, String code, String status, UUID hubId) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, ?, 'E_BIKE', ?, ?, 80)
        """,
        id,
        code,
        status,
        hubId);
    return id;
  }

  // A vehicle registered at a given time: it is in the fleet from then on (RIA-122).
  public static UUID vehicle(
      JdbcTemplate jdbc, String code, String status, UUID hubId, Instant registeredAt) {
    var id = vehicle(jdbc, code, status, hubId);
    jdbc.update("update vehicle set created_at = ? where id = ?", Timestamp.from(registeredAt), id);
    return id;
  }

  // A hub of a hotel of the group (V1 seeds the hotels with fixed ids, such as MARES_CENTRO).
  public static UUID hotelHub(JdbcTemplate jdbc, String name, String hotelId) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, ?, 'HOTEL', ?::uuid, 40.64, -8.65, 20)
        """,
        id,
        name,
        hotelId);
    return id;
  }

  // An ended trip that started and ended at the same hub (RIA-122 reads them for the KPIs).
  public static UUID endedTrip(
      JdbcTemplate jdbc,
      UUID passId,
      UUID vehicleId,
      UUID hubId,
      Instant startedAt,
      Instant endedAt) {
    return endedTrip(jdbc, passId, vehicleId, hubId, hubId, startedAt, endedAt);
  }

  // An ended trip with the used reservation it started from.
  public static UUID endedTrip(
      JdbcTemplate jdbc,
      UUID passId,
      UUID vehicleId,
      UUID startHubId,
      UUID endHubId,
      Instant startedAt,
      Instant endedAt) {
    var id = trip(jdbc, passId, vehicleId, startHubId, startedAt, "IN_USE");
    jdbc.update(
        "update trip set status = 'ENDED', ended_at = ?, end_hub_id = ? where id = ?",
        Timestamp.from(endedAt),
        endHubId,
        id);
    return id;
  }

  // A trip still in use, started at the given hub.
  public static UUID tripInUse(
      JdbcTemplate jdbc, UUID passId, UUID vehicleId, UUID startHubId, Instant startedAt) {
    return trip(jdbc, passId, vehicleId, startHubId, startedAt, "IN_USE");
  }

  private static UUID trip(
      JdbcTemplate jdbc,
      UUID passId,
      UUID vehicleId,
      UUID startHubId,
      Instant startedAt,
      String status) {
    var reservationId = UUID.randomUUID();
    jdbc.update(
        """
        insert into reservation (id, pass_id, vehicle_id, vehicle_code, hub_id, status, created_at,
                                 expires_at)
        select ?, ?, v.id, v.code, ?, 'USED', ?, ?
        from vehicle v where v.id = ?
        """,
        reservationId,
        passId,
        startHubId,
        Timestamp.from(startedAt),
        Timestamp.from(startedAt.plusSeconds(900)),
        vehicleId);
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into trip (id, guest_id, pass_id, reservation_id, vehicle_id, vehicle_code, hub_id,
                          status, requested_at, started_at)
        select ?, p.guest_id, p.id, ?, v.id, v.code, ?, ?, ?, ?
        from pass p, vehicle v where p.id = ? and v.id = ?
        """,
        id,
        reservationId,
        startHubId,
        status,
        Timestamp.from(startedAt),
        Timestamp.from(startedAt),
        passId,
        vehicleId);
    return id;
  }

  // resolvedAt null: the ticket is still open; a closed ticket names a technician (V20).
  public static UUID ticket(
      JdbcTemplate jdbc, UUID vehicleId, Instant openedAt, Instant resolvedAt) {
    var id = UUID.randomUUID();
    boolean closed = resolvedAt != null;
    jdbc.update(
        """
        insert into maintenance_ticket (id, vehicle_id, source, status, description, opened_at,
                                        sla_due_at, technician_id, assigned_at, resolved_at)
        values (?, ?, 'OPERATOR', ?, 'Flat tyre', ?, ?, ?, ?, ?)
        """,
        id,
        vehicleId,
        closed ? "CLOSED" : "OPEN",
        Timestamp.from(openedAt),
        Timestamp.from(openedAt.plusSeconds(86_400)),
        closed ? UUID.randomUUID().toString() : null,
        closed ? Timestamp.from(openedAt) : null,
        closed ? Timestamp.from(resolvedAt) : null);
    return id;
  }
}
