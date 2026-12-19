package com.riaride.fleet.internal.domain;

import com.riaride.fleet.FaultHandling;
import com.riaride.fleet.ServiceReturn;
import com.riaride.fleet.VehicleBatteryTooLowException;
import com.riaride.fleet.VehicleNotBookableException;
import com.riaride.fleet.VehicleType;
import com.riaride.telemetry.VehicleTelemetryReceived;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.data.domain.Persistable;

/**
 * A vehicle of the fleet and its latest known state.
 *
 * <p>The code (for example EB-601) is the id the simulator uses in its MQTT topics. An operator
 * registers it at a hub (RIA-57); telemetry then reports its battery (RIA-59), lock state, position
 * and the hub it is at (RIA-58).
 */
@Entity
@Table(name = "vehicle")
public class Vehicle implements Persistable<UUID> {

  /**
   * How far ahead of the server clock a telemetry timestamp may be (clock skew between the
   * simulator and the platform); a reading further ahead is ignored. The telemetry module owns the
   * value, so the telemetry lag applies the same limit (RIA-1159).
   */
  public static final Duration MAX_CLOCK_AHEAD = VehicleTelemetryReceived.MAX_CLOCK_AHEAD;

  public static final int MAX_CODE_LENGTH = 32;

  // The same rule as the MQTT topics (riaride/vehicles/{code}/telemetry): letters, digits and
  // hyphens only, so every registered code can appear in a topic. No spaces, slashes or wildcards.
  private static final Pattern CODE = Pattern.compile("[A-Za-z0-9-]{1," + MAX_CODE_LENGTH + "}");

  // The statuses an operator may ask for (RIA-91): activate, deactivate and retire.
  private static final Set<VehicleStatus> OPERATOR_STATUSES =
      EnumSet.of(VehicleStatus.AVAILABLE, VehicleStatus.MAINTENANCE, VehicleStatus.RETIRED);

  @Id private UUID id;

  @Column(nullable = false, updatable = false, length = 32)
  private String code;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false)
  private VehicleType type;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private VehicleStatus status;

  @Column(name = "hub_id")
  private UUID hubId;

  // Null until the first telemetry reading arrives.
  @Column(name = "battery_pct")
  private Integer batteryPct;

  @Column(name = "last_telemetry_at")
  private Instant lastTelemetryAt;

  // The rest of the latest telemetry reading (RIA-58); all null until the first one arrives.
  @Column(name = "last_telemetry_message_id")
  private UUID lastTelemetryMessageId;

  @Enumerated(EnumType.STRING)
  @Column(name = "lock_state")
  private LockState lockState;

  // The hub the simulator reports. Never copied to hubId: bookings and trips own where a vehicle
  // is docked (BR10), and the simulator may report a hub the platform does not know.
  @Column(name = "reported_hub_id")
  private UUID reportedHubId;

  @Column(name = "latitude")
  private Double latitude;

  @Column(name = "longitude")
  private Double longitude;

  // A fault was reported while the bike was in use (RIA-92): the trip continues, and the trip end
  // moves the bike to maintenance instead of available.
  @Column(name = "maintenance_pending", nullable = false)
  private boolean maintenancePending;

  // An operator took the bike out of service (RIA-91): closing its tickets does not make it
  // available again (RIA-94); only the operator activates it.
  @Column(name = "deactivated_by_operator", nullable = false)
  private boolean deactivatedByOperator;

  // When the bike was registered, set by the database (V5); a hotel's fleet counts it from then
  // (RIA-122).
  @Column(name = "created_at", insertable = false, updatable = false)
  private Instant createdAt;

  // Telemetry updates the battery while bookings and maintenance change the status: without the
  // lock, a transaction that loaded the vehicle earlier would write its old status back.
  @Version private long version;

  // The id is assigned in the domain, so JPA cannot tell a new vehicle from an existing one.
  @Transient private boolean isNew;

  /** Creates an empty vehicle; for JPA only. */
  protected Vehicle() {
    // for JPA
  }

  private Vehicle(String code, VehicleType type, UUID hubId) {
    this.id = UUID.randomUUID();
    this.code = code;
    this.type = type;
    this.status = VehicleStatus.AVAILABLE;
    this.hubId = hubId;
    this.isNew = true;
  }

  /**
   * Registers a new vehicle with a random id, docked at a hub and available, with no battery
   * reading yet.
   *
   * <p>Whether the hub exists and has a free slot needs the other vehicles, so
   * RegisterVehicleService checks it.
   *
   * @param code 1 to 32 letters, digits or hyphens, so it can appear in an MQTT topic
   * @param type the vehicle's type
   * @param hubId the hub the vehicle is docked at
   * @throws InvalidVehicleException when the code is invalid or the type or hub is missing
   */
  public static Vehicle register(String code, VehicleType type, UUID hubId) {
    if (code == null || !CODE.matcher(code).matches()) {
      throw new InvalidVehicleException(
          "code", "A vehicle code has 1 to " + MAX_CODE_LENGTH + " letters, digits or hyphens.");
    }
    if (type == null) {
      throw new InvalidVehicleException("type", "A vehicle needs a type.");
    }
    if (hubId == null) {
      throw new InvalidVehicleException("hub", "A new vehicle must be docked at a hub.");
    }
    return new Vehicle(code, type, hubId);
  }

  // A vehicle already in a given lifecycle state, so the domain tests reach every state directly.
  static Vehicle withStatus(String code, VehicleType type, UUID hubId, VehicleStatus status) {
    var vehicle = new Vehicle(code, type, hubId);
    vehicle.status = status;
    return vehicle;
  }

  /**
   * Tells whether the vehicle can be booked: only when available, at its hub as far as telemetry
   * says (not reporting itself unlocked, RIA-1134, nor at another hub, RIA-1135), and the battery
   * is at or above the policy's minimum (BR12).
   */
  public boolean isBookable(BookingBatteryPolicy policy) {
    return status == VehicleStatus.AVAILABLE
        && lockState != LockState.UNLOCKED
        && (reportedHubId == null || reportedHubId.equals(hubId))
        && policy.allowsBooking(battery());
  }

  /**
   * Tells whether the vehicle is docked and locked, as its latest reading says, at a hub other than
   * the one the platform has it at (RIA-1135): then it is not offered, and it is sent back to its
   * hub. A reserved bike is left alone, as it is about to be unlocked for its trip; an unlocked one
   * is locked by the trips module instead (RIA-1134).
   *
   * @return true when available or in maintenance, locked, and reporting another hub
   */
  public boolean isLockedAtAnotherHub() {
    return (status == VehicleStatus.AVAILABLE || status == VehicleStatus.MAINTENANCE)
        && hubId != null
        && lockState == LockState.LOCKED
        && reportedHubId != null
        && !reportedHubId.equals(hubId);
  }

  /**
   * Reserves the vehicle for a trip that is starting (RIA-54); the same rule as booking applies.
   *
   * @throws VehicleNotBookableException when the vehicle is not bookable under the policy (BR12): a
   *     {@link VehicleBatteryTooLowException} when it is available but its battery reading is below
   *     the minimum (RIA-1156)
   */
  public void reserve(BookingBatteryPolicy policy) {
    if (status == VehicleStatus.AVAILABLE) {
      requireBatteryToRide(policy);
    }
    if (!isBookable(policy)) {
      throw new VehicleNotBookableException();
    }
    this.status = VehicleStatus.RESERVED;
  }

  /**
   * Checks the battery again before a held bike is ridden: it may have fallen while the bike was
   * held (BR12, RIA-1155). A bike with no reading yet is left to the other checks.
   *
   * @throws VehicleBatteryTooLowException when the latest battery reading is below the minimum
   */
  public void requireBatteryToRide(BookingBatteryPolicy policy) {
    var level = battery();
    if (level != null && !policy.allowsBooking(level)) {
      throw new VehicleBatteryTooLowException(policy.minimumPercent());
    }
  }

  /**
   * Makes the bike available again after its reservation ended without a ride (BR11).
   *
   * <p>Only a reserved bike changes, so a bike an operator took out of service in the meantime
   * stays out.
   */
  public void release() {
    if (status == VehicleStatus.RESERVED) {
      this.status = VehicleStatus.AVAILABLE;
    }
  }

  /**
   * Activates (maintenance to available), deactivates (available to maintenance) or retires
   * (available or maintenance to retired) the vehicle as an operator asks (RIA-91).
   *
   * <p>Reserved and in use are reached by booking and riding, so the operator never sets them, and
   * the other transitions of the lifecycle belong to bookings, trips and faults. A technician
   * returns a bike to service by closing its ticket instead ({@link #returnToService}, RIA-94),
   * unless an operator deactivated it: the bike records that, so the repair does not undo the
   * operator's decision. Asking for the current status changes nothing. A retired vehicle leaves
   * the network, so it no longer takes a slot at its hub and guests no longer see it there.
   *
   * @throws InvalidVehicleException when the target is not AVAILABLE, MAINTENANCE or RETIRED
   * @throws VehicleStatusChangeRefusedException when the vehicle is reserved or in use, or cannot
   *     reach the target from its current status
   */
  public void changeStatusAsOperator(VehicleStatus target) {
    if (!OPERATOR_STATUSES.contains(target)) {
      throw new InvalidVehicleException(
          "status", "An operator can only make a vehicle available, maintenance or retired.");
    }
    if (target == status) {
      return;
    }
    if (status == VehicleStatus.RESERVED
        || status == VehicleStatus.IN_USE
        || !status.canChangeTo(target)) {
      throw new VehicleStatusChangeRefusedException(status, target);
    }
    this.status = target;
    this.deactivatedByOperator = target == VehicleStatus.MAINTENANCE;
    if (target == VehicleStatus.RETIRED) {
      this.hubId = null;
    }
  }

  /**
   * Moves the docked vehicle to another hub (RIA-133, redistribution).
   *
   * <p>Only an available vehicle, or one in maintenance (a broken bike goes to the workshop hub),
   * can be moved: a reserved one is held for a guest, one in use is not docked, a retired one is
   * out of the network. Asking for the hub it is at changes nothing. Whether the hub has a free
   * slot needs the other vehicles, so RelocateVehicleService checks it.
   *
   * @throws IllegalArgumentException when the hub id is null
   * @throws VehicleNotRelocatableException when the vehicle is reserved, in use or retired
   */
  public void relocateTo(UUID targetHubId) {
    if (targetHubId == null) {
      throw new IllegalArgumentException("A bike is moved to a hub");
    }
    if (status != VehicleStatus.AVAILABLE && status != VehicleStatus.MAINTENANCE) {
      throw new VehicleNotRelocatableException();
    }
    this.hubId = targetHubId;
  }

  /**
   * Puts the reserved vehicle in use once telemetry confirmed the unlock; it leaves its hub, so it
   * no longer takes a slot.
   *
   * @throws IllegalStateException when the vehicle is not reserved
   */
  public void startRide() {
    if (status != VehicleStatus.RESERVED) {
      throw new IllegalStateException("Only a reserved vehicle can start a ride");
    }
    this.status = VehicleStatus.IN_USE;
    this.hubId = null;
  }

  /**
   * Docks the vehicle at the hub where its trip ended (RIA-55, BR10).
   *
   * <p>The vehicle can then be booked again, unless a fault was reported during the trip (RIA-92):
   * then it is in maintenance. Its lock state and reported hub are unknown until its next reading.
   * Whether the hub has a free slot needs the other vehicles, so VehicleDockingService checks it.
   *
   * @throws IllegalArgumentException when the hub id is null
   * @throws IllegalStateException when the vehicle is not in use
   */
  public void endRide(UUID hubId) {
    if (hubId == null) {
      throw new IllegalArgumentException("A ride ends at a hub");
    }
    if (status != VehicleStatus.IN_USE) {
      throw new IllegalStateException("Only a vehicle in use can end a ride");
    }
    this.status = maintenancePending ? VehicleStatus.MAINTENANCE : VehicleStatus.AVAILABLE;
    this.maintenancePending = false;
    this.hubId = hubId;
    // The ride's readings said UNLOCKED and named no hub; the bike is sent LOCK at this hub, so its
    // lock state and hub are unknown until it reports again (RIA-1134, RIA-1135).
    this.lockState = null;
    this.reportedHubId = null;
  }

  /**
   * Takes the bike out of service after a fault was reported on it (RIA-92), so that no guest can
   * book it.
   *
   * <p>An available or reserved bike moves to maintenance at its hub; a bike in use keeps its
   * status until its trip ends ({@link #endRide}); a bike already in maintenance stays as it is.
   *
   * @return what was done with the bike
   * @throws VehicleStatusChangeRefusedException when the bike is retired: it never returns to the
   *     lifecycle
   */
  public FaultHandling reportFault() {
    return switch (status) {
      case AVAILABLE -> {
        this.status = VehicleStatus.MAINTENANCE;
        yield FaultHandling.OUT_OF_SERVICE;
      }
      case RESERVED -> {
        this.status = VehicleStatus.MAINTENANCE;
        yield FaultHandling.OUT_OF_SERVICE_WAS_RESERVED;
      }
      case IN_USE -> {
        this.maintenancePending = true;
        yield FaultHandling.PENDING_UNTIL_TRIP_ENDS;
      }
      case MAINTENANCE -> FaultHandling.ALREADY_OUT_OF_SERVICE;
      case RETIRED ->
          throw new VehicleStatusChangeRefusedException(status, VehicleStatus.MAINTENANCE);
    };
  }

  /**
   * Returns the bike to service after its last open ticket was closed after the repair (RIA-94).
   *
   * <p>A bike in maintenance becomes available at its hub, and a bike in use is no longer flagged,
   * so its trip end makes it available. A bike an operator deactivated stays in maintenance until
   * the operator activates it. A bike already in service (an operator activated it, or a guest
   * booked it since) and a retired bike stay as they are.
   *
   * @return what was done with the bike
   */
  public ServiceReturn returnToService() {
    if (status == VehicleStatus.MAINTENANCE && !deactivatedByOperator) {
      this.status = VehicleStatus.AVAILABLE;
      return ServiceReturn.BACK_IN_SERVICE;
    }
    if (status == VehicleStatus.IN_USE && maintenancePending) {
      this.maintenancePending = false;
      return ServiceReturn.PENDING_CLEARED;
    }
    return ServiceReturn.UNCHANGED;
  }

  /**
   * Replaces the bike's battery with a fully charged pack (100 %) at {@code now} (RIA-3822).
   *
   * <p>Also advances {@code lastTelemetryAt} to at least {@code now}, so an in-flight telemetry
   * reading emitted before the swap cannot overwrite the 100 % charge with the old low battery.
   *
   * @param now the server's current instant
   * @throws IllegalArgumentException when {@code now} is null
   * @throws VehicleStatusChangeRefusedException when the bike is retired
   */
  public void swapBattery(Instant now) {
    if (now == null) {
      throw new IllegalArgumentException("A battery swap needs a time");
    }
    if (status == VehicleStatus.RETIRED) {
      throw new VehicleStatusChangeRefusedException(status, status);
    }
    this.batteryPct = 100;
    if (this.lastTelemetryAt == null || now.isAfter(this.lastTelemetryAt)) {
      this.lastTelemetryAt = now;
    }
  }

  /**
   * Records a telemetry battery reading. It never changes the status.
   *
   * <p>A reading older than the last one is ignored: with QoS 1, a redelivered or late message must
   * never make a low-battery bike bookable again (BR12). A reading stamped more than
   * MAX_CLOCK_AHEAD (1 minute) after the server's now is ignored too: the timestamp comes from the
   * simulator's clock, and a reading from the future would otherwise hide every correct reading
   * until that time. A reading up to that minute ahead is applied, but its time is kept as the
   * server's now at most, so the correct readings after it are not ignored as older (RIA-1158).
   *
   * @param level the reported battery level
   * @param readAt when the simulator took the reading
   * @param now the server's current instant
   */
  public void recordBattery(BatteryLevel level, Instant readAt, Instant now) {
    if (!isCurrent(readAt, now)) {
      return;
    }
    this.batteryPct = level.percent();
    this.lastTelemetryAt = boundedByNow(readAt, now);
  }

  /**
   * Records a whole telemetry reading (RIA-58), with the same rules as {@link #recordBattery}. A
   * message already applied is ignored, so a QoS 1 redelivery does not count twice; two readings
   * with the same time but different ids are both applied, the later one last. It never changes the
   * status or the hub the vehicle is docked at.
   *
   * @param reading the reading, as the telemetry adapter parsed it
   * @param now the server's current instant
   * @return whether the reading was applied and, if not, why
   */
  public TelemetryOutcome recordTelemetry(TelemetryReading reading, Instant now) {
    if (reading.messageId().equals(lastTelemetryMessageId)) {
      return TelemetryOutcome.REPEATED;
    }
    if (isAheadOfClock(reading.readAt(), now)) {
      return TelemetryOutcome.AHEAD_OF_CLOCK;
    }
    if (!isCurrent(reading.readAt(), now)) {
      return TelemetryOutcome.OUT_OF_ORDER;
    }
    this.batteryPct = reading.battery().percent();
    this.lastTelemetryAt = boundedByNow(reading.readAt(), now);
    this.lastTelemetryMessageId = reading.messageId();
    this.lockState = reading.lockState();
    this.reportedHubId = reading.reportedHubId();
    this.latitude = reading.latitude();
    this.longitude = reading.longitude();
    return TelemetryOutcome.APPLIED;
  }

  // More than MAX_CLOCK_AHEAD after the server's now: the simulator's clock is wrong (RIA-1159).
  private static boolean isAheadOfClock(Instant readAt, Instant now) {
    return readAt.isAfter(now.plus(MAX_CLOCK_AHEAD));
  }

  // Neither from more than MAX_CLOCK_AHEAD after now nor older than the last reading applied.
  private boolean isCurrent(Instant readAt, Instant now) {
    return !isAheadOfClock(readAt, now)
        && (lastTelemetryAt == null || !readAt.isBefore(lastTelemetryAt));
  }

  // A clock slightly ahead must not hide the readings after it (RIA-1158).
  private static Instant boundedByNow(Instant readAt, Instant now) {
    return readAt.isAfter(now) ? now : readAt;
  }

  /** Returns the latest battery reading, or null before the first telemetry reading. */
  public BatteryLevel battery() {
    return batteryPct == null ? null : BatteryLevel.of(batteryPct);
  }

  @Override
  public UUID getId() {
    return id;
  }

  @Override
  public boolean isNew() {
    return isNew;
  }

  @PostLoad
  @PostPersist
  void markNotNew() {
    this.isNew = false;
  }

  public String getCode() {
    return code;
  }

  public VehicleType getType() {
    return type;
  }

  public VehicleStatus getStatus() {
    return status;
  }

  public UUID getHubId() {
    return hubId;
  }

  public boolean isMaintenancePending() {
    return maintenancePending;
  }

  public boolean isDeactivatedByOperator() {
    return deactivatedByOperator;
  }

  public Instant getLastTelemetryAt() {
    return lastTelemetryAt;
  }

  public LockState getLockState() {
    return lockState;
  }

  public UUID getReportedHubId() {
    return reportedHubId;
  }

  public Double getLatitude() {
    return latitude;
  }

  public Double getLongitude() {
    return longitude;
  }
}
