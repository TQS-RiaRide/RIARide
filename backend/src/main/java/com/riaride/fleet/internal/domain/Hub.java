package com.riaride.fleet.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;
import org.hibernate.annotations.SQLRestriction;
import org.springframework.data.domain.Persistable;

/**
 * A place where bikes are docked and where trips start and end (RIA-56).
 *
 * <p>A hub is at a hotel of the group or at a tourist spot, with a position in decimal degrees and
 * room for a number of bikes (BR10).
 *
 * <p>A removed hub (RIA-1149) keeps its row, for the trips and KPIs that reference it, and every
 * query of the entity leaves it out.
 */
@Entity
@Table(name = "hub")
@SQLRestriction("removed_at is null")
public class Hub implements Persistable<UUID> {

  public static final int MAX_NAME_LENGTH = 120;
  static final int MIN_CAPACITY = 1;
  // The largest hub the group runs (Product Owner, RIA-1154).
  static final int MAX_CAPACITY = 50;
  static final double MAX_LATITUDE = 90.0;
  static final double MAX_LONGITUDE = 180.0;
  // The mean radius of the Earth, which the haversine formula assumes is a sphere.
  static final double EARTH_RADIUS_METERS = 6_371_000;

  // No invisible character belongs in a name: no C0 or C1 control character (Unicode category
  // Cc, which includes the NUL that PostgreSQL rejects) and no format character (category Cf, such
  // as the zero-width space or the right-to-left override).
  private static final Pattern INVISIBLE_CHARACTER = Pattern.compile("[\\p{Cc}\\p{Cf}]");

  @Id private UUID id;

  @Column(nullable = false, length = MAX_NAME_LENGTH)
  private String name;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false)
  private HubKind kind;

  @Column(name = "hotel_id", updatable = false)
  private UUID hotelId;

  @Column(nullable = false)
  private double latitude;

  @Column(nullable = false)
  private double longitude;

  @Column(nullable = false)
  private int capacity;

  @Column(name = "removed_at")
  private Instant removedAt;

  // The id is assigned in the domain, so JPA cannot tell a new hub from an existing one.
  @Transient private boolean isNew;

  /** Creates an empty hub; for JPA only. */
  protected Hub() {
    // for JPA
  }

  private Hub(
      String name, HubKind kind, UUID hotelId, double latitude, double longitude, int capacity) {
    this.id = UUID.randomUUID();
    this.name = name;
    this.kind = kind;
    this.hotelId = hotelId;
    this.latitude = latitude;
    this.longitude = longitude;
    this.capacity = capacity;
    this.isNew = true;
  }

  /**
   * Registers a new hub with a random id.
   *
   * <p>The name is stored without leading and trailing spaces (see {@link Names#stripSpaces}).
   *
   * @param name the hub's name: at most {@value #MAX_NAME_LENGTH} characters, with no control or
   *     format characters
   * @param kind whether the hub is at a hotel or at a tourist spot
   * @param hotelId the hotel a HOTEL hub belongs to, and null for a TOURIST_SPOT hub
   * @param latitude the latitude in decimal degrees, from -90 to 90
   * @param longitude the longitude in decimal degrees, from -180 to 180
   * @param capacity how many bikes the hub takes, at least 1 (BR10)
   * @throws InvalidHubException when a detail breaks one of these rules
   */
  public static Hub register(
      String name, HubKind kind, UUID hotelId, double latitude, double longitude, int capacity) {
    final var strippedName = validName(name);
    validateKindAndHotel(kind, hotelId);
    validatePosition(latitude, longitude);
    requireValidCapacity(capacity);
    return new Hub(strippedName, kind, hotelId, latitude, longitude, capacity);
  }

  /**
   * Checks that a hub has room for 1 to 50 bikes, when registered and whenever its capacity changes
   * (BR10, RIA-1154).
   *
   * @throws InvalidHubException when the capacity is below 1 or above 50
   */
  public static void requireValidCapacity(int capacity) {
    if (capacity < MIN_CAPACITY) {
      throw new InvalidHubException(
          "capacity", "A hub must have room for at least " + MIN_CAPACITY + " bike.");
    }
    if (capacity > MAX_CAPACITY) {
      throw new InvalidHubException(
          "capacity", "A hub can have room for at most " + MAX_CAPACITY + " bikes.");
    }
  }

  /**
   * Sets how many bikes the hub takes, as the hotel group decides (RIA-96, BR10).
   *
   * <p>The fleet module checks, under the hub's lock, that the bikes already docked there still
   * fit.
   *
   * @throws InvalidHubException when the capacity is below 1
   */
  public void changeCapacity(int capacity) {
    requireValidCapacity(capacity);
    this.capacity = capacity;
  }

  /**
   * Renames and moves the hub (RIA-1149). Every detail is checked before any of them changes.
   *
   * @throws InvalidHubException when a detail breaks a rule of {@link #register}
   */
  public void revise(String name, double latitude, double longitude) {
    final var strippedName = validName(name);
    validatePosition(latitude, longitude);
    this.name = strippedName;
    this.latitude = latitude;
    this.longitude = longitude;
  }

  /**
   * Takes the hub out of the network (RIA-1149). The fleet module checks first, under the hub's
   * lock, that no bike is docked there and no route goes through it.
   */
  public void remove(Instant at) {
    this.removedAt = at;
  }

  /**
   * Returns the name as it would be stored, without leading and trailing spaces.
   *
   * @throws InvalidHubException when it is not a valid hub name
   */
  public static String validName(String name) {
    var stripped = name == null ? "" : Names.stripSpaces(name);
    if (stripped.isEmpty()) {
      throw new InvalidHubException("name", "A hub needs a name.");
    }
    if (stripped.length() > MAX_NAME_LENGTH) {
      throw new InvalidHubException(
          "name", "A hub name must have at most " + MAX_NAME_LENGTH + " characters.");
    }
    if (INVISIBLE_CHARACTER.matcher(stripped).find()) {
      throw new InvalidHubException(
          "name", "A hub name must not contain control or format characters.");
    }
    return stripped;
  }

  private static void validateKindAndHotel(HubKind kind, UUID hotelId) {
    if (kind == null) {
      throw new InvalidHubException("kind", "A hub must be at a hotel or at a tourist spot.");
    }
    if (kind == HubKind.HOTEL && hotelId == null) {
      throw new InvalidHubException("hotel", "A hotel hub must name the hotel it belongs to.");
    }
    requireNoHotelForTouristSpot(kind, hotelId != null);
  }

  /**
   * Checks that a tourist spot hub belongs to no hotel.
   *
   * <p>Callers that resolve the hotel from its name check this first, so the kind decides whether a
   * hotel is allowed before the hotel is looked up.
   *
   * @throws InvalidHubException when the kind is TOURIST_SPOT and a hotel is given
   */
  public static void requireNoHotelForTouristSpot(HubKind kind, boolean hasHotel) {
    if (kind == HubKind.TOURIST_SPOT && hasHotel) {
      throw new InvalidHubException("hotel", "A tourist spot hub must not belong to a hotel.");
    }
  }

  // Comparisons are false for NaN, so NaN is rejected along with the infinities.
  private static void validatePosition(double latitude, double longitude) {
    if (!(latitude >= -MAX_LATITUDE && latitude <= MAX_LATITUDE)) {
      throw new InvalidHubException("latitude", "The latitude must be from -90 to 90 degrees.");
    }
    if (!(longitude >= -MAX_LONGITUDE && longitude <= MAX_LONGITUDE)) {
      throw new InvalidHubException("longitude", "The longitude must be from -180 to 180 degrees.");
    }
  }

  /**
   * Returns the straight-line (great-circle) distance to another hub in metres, by the haversine
   * formula.
   *
   * <p>A full hub uses it to suggest the nearest ones (RIA-55, architecture section 7). At the
   * scale of a city the sphere is accurate to well under 1 %.
   */
  public double metersTo(Hub other) {
    var fromLatitude = Math.toRadians(latitude);
    var toLatitude = Math.toRadians(other.latitude);
    var latitudeDelta = toLatitude - fromLatitude;
    var longitudeDelta = Math.toRadians(other.longitude - longitude);
    var haversine =
        Math.pow(Math.sin(latitudeDelta / 2), 2)
            + Math.cos(fromLatitude)
                * Math.cos(toLatitude)
                * Math.pow(Math.sin(longitudeDelta / 2), 2);
    return 2 * EARTH_RADIUS_METERS * Math.asin(Math.sqrt(haversine));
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

  public String getName() {
    return name;
  }

  public HubKind getKind() {
    return kind;
  }

  public UUID getHotelId() {
    return hotelId;
  }

  public double getLatitude() {
    return latitude;
  }

  public double getLongitude() {
    return longitude;
  }

  public int getCapacity() {
    return capacity;
  }

  public Instant getRemovedAt() {
    return removedAt;
  }
}
