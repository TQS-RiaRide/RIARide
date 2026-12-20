package com.riaride.passes.internal.domain;

import com.riaride.fleet.VehicleType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * The vehicle types a hotel allows its guests to book and ride (RIA-3823, BR14).
 *
 * <p>At least one vehicle type must always be allowed.
 */
@Entity
@Table(name = "hotel_vehicle_type_rule")
public class HotelVehicleTypeRule implements Persistable<UUID> {

  @Id
  @Column(name = "hotel_id", nullable = false, updatable = false)
  private UUID hotelId;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(
      name = "hotel_allowed_vehicle_type",
      joinColumns = @JoinColumn(name = "hotel_id"))
  @Enumerated(EnumType.STRING)
  @Column(name = "vehicle_type", nullable = false, length = 16)
  private Set<VehicleType> allowedTypes = EnumSet.noneOf(VehicleType.class);

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version private long version;

  @Transient private boolean isNew;

  /** Creates an empty rule; for JPA only. */
  protected HotelVehicleTypeRule() {
    // for JPA
  }

  private HotelVehicleTypeRule(UUID hotelId, Set<VehicleType> allowedTypes, Instant updatedAt) {
    this.hotelId = hotelId;
    this.allowedTypes = EnumSet.copyOf(allowedTypes);
    this.updatedAt = updatedAt;
    this.isNew = true;
  }

  /**
   * Validates that at least one non-null vehicle type is provided.
   *
   * @param allowedTypes the requested vehicle types
   * @return an immutable copy as an {@link EnumSet}
   * @throws InvalidUsageRuleException if the set is null, empty, or contains null
   */
  public static Set<VehicleType> requireValidAllowedTypes(Set<VehicleType> allowedTypes) {
    if (allowedTypes == null || allowedTypes.isEmpty()) {
      throw new InvalidUsageRuleException(
          "allowedTypes", "At least one vehicle type must be allowed.");
    }
    var copy = EnumSet.noneOf(VehicleType.class);
    for (var type : allowedTypes) {
      if (type == null) {
        throw new InvalidUsageRuleException(
            "allowedTypes", "Vehicle types cannot contain null values.");
      }
      copy.add(type);
    }
    return copy;
  }

  /**
   * Creates a new rule for a hotel.
   *
   * @param hotelId the hotel's id
   * @param allowedTypes the allowed vehicle types (at least one)
   * @param updatedAt when the rule is set
   * @return the new rule
   */
  public static HotelVehicleTypeRule create(
      UUID hotelId, Set<VehicleType> allowedTypes, Instant updatedAt) {
    if (hotelId == null) {
      throw new IllegalArgumentException("A hotel vehicle type rule needs a hotel id");
    }
    if (updatedAt == null) {
      throw new IllegalArgumentException("A hotel vehicle type rule needs an updated time");
    }
    return new HotelVehicleTypeRule(hotelId, requireValidAllowedTypes(allowedTypes), updatedAt);
  }

  /**
   * Updates the allowed vehicle types for the hotel.
   *
   * @param allowedTypes the new allowed vehicle types (at least one)
   * @param updatedAt when the change happens
   */
  public void update(Set<VehicleType> allowedTypes, Instant updatedAt) {
    if (updatedAt == null) {
      throw new IllegalArgumentException("A hotel vehicle type rule needs an updated time");
    }
    this.allowedTypes = requireValidAllowedTypes(allowedTypes);
    this.updatedAt = updatedAt;
  }

  /**
   * Tells whether the hotel allows the given vehicle type (BR14).
   *
   * @param type the vehicle type to check
   * @return true if allowed
   */
  public boolean allows(VehicleType type) {
    return type != null && allowedTypes.contains(type);
  }

  @Override
  public UUID getId() {
    return hotelId;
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

  public UUID getHotelId() {
    return hotelId;
  }

  public Set<VehicleType> getAllowedTypes() {
    return Collections.unmodifiableSet(EnumSet.copyOf(allowedTypes));
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }
}
