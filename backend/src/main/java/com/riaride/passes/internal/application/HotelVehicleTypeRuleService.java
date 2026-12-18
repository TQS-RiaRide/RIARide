package com.riaride.passes.internal.application;

import com.riaride.accounts.HotelDirectory;
import com.riaride.accounts.HotelSummary;
import com.riaride.fleet.VehicleType;
import com.riaride.passes.internal.domain.HotelVehicleTypeRule;
import com.riaride.passes.internal.persistence.HotelVehicleTypeRuleRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads and updates per-hotel allowed vehicle type rules (RIA-3823, BR14).
 *
 * <p>Hotels without an explicit rule row default to allowing every {@link VehicleType}.
 */
@Service
public class HotelVehicleTypeRuleService {

  private static final Set<VehicleType> ALL_TYPES =
      Collections.unmodifiableSet(EnumSet.allOf(VehicleType.class));

  private final HotelVehicleTypeRuleRepository rules;
  private final HotelDirectory hotels;
  private final Clock clock;

  /** Creates the service with its repository, hotel directory, and clock. */
  public HotelVehicleTypeRuleService(
      HotelVehicleTypeRuleRepository rules, HotelDirectory hotels, Clock clock) {
    this.rules = rules;
    this.hotels = hotels;
    this.clock = clock;
  }

  /**
   * Lists the allowed vehicle type rules for every hotel the editor may manage.
   *
   * @param editor the caller's privileges
   * @return one view per visible hotel, sorted by hotel name
   */
  @Transactional(readOnly = true)
  public List<HotelRuleView> listFor(HotelRuleEditor editor) {
    var byHotel =
        rules.findAll().stream()
            .collect(Collectors.toMap(HotelVehicleTypeRule::getHotelId, Function.identity()));
    return hotels.findAll().stream()
        .filter(hotel -> editor.canEdit(hotel.id()))
        .map(hotel -> view(hotel, byHotel.get(hotel.id())))
        .toList();
  }

  /**
   * Updates the allowed vehicle types for a hotel.
   *
   * @param hotelId the hotel whose rule is being changed
   * @param allowedTypes the new allowed vehicle types (at least one)
   * @param editor who asks for the change
   * @return the updated view
   * @throws com.riaride.passes.internal.domain.InvalidUsageRuleException if {@code allowedTypes} is
   *     null, empty, or contains null
   * @throws HotelNotFoundException if no hotel has this id
   * @throws HotelRuleAccessDeniedException if the editor may not manage this hotel
   */
  @Transactional
  public HotelRuleView change(UUID hotelId, Set<VehicleType> allowedTypes, HotelRuleEditor editor) {
    var validTypes = HotelVehicleTypeRule.requireValidAllowedTypes(allowedTypes);
    var hotel =
        hotels.findAll().stream()
            .filter(h -> h.id().equals(hotelId))
            .findFirst()
            .orElseThrow(HotelNotFoundException::new);
    if (!editor.canEdit(hotel.id())) {
      throw new HotelRuleAccessDeniedException();
    }
    var now = clock.instant();
    var rule =
        rules
            .findByIdForUpdate(hotel.id())
            .map(existing -> {
              existing.update(validTypes, now);
              return existing;
            })
            .orElseGet(() -> HotelVehicleTypeRule.create(hotel.id(), validTypes, now));
    var saved = rules.saveAndFlush(rule);
    return view(hotel, saved);
  }

  /**
   * Tells whether the given hotel allows the vehicle type (BR14).
   *
   * @param hotelId the guest's stay hotel id
   * @param vehicleType the vehicle type to check
   * @return true if allowed (defaults to true if the hotel has no rule row yet)
   */
  @Transactional(readOnly = true)
  public boolean isAllowed(UUID hotelId, VehicleType vehicleType) {
    if (vehicleType == null) {
      return false;
    }
    return rules.findById(hotelId).map(rule -> rule.allows(vehicleType)).orElse(true);
  }

  /**
   * Returns the set of vehicle types allowed by the given hotel (BR14).
   *
   * @param hotelId the hotel id
   * @return unmodifiable set of allowed vehicle types (all types if no rule row exists)
   */
  @Transactional(readOnly = true)
  public Set<VehicleType> allowedTypesFor(UUID hotelId) {
    return rules.findById(hotelId).map(HotelVehicleTypeRule::getAllowedTypes).orElse(ALL_TYPES);
  }

  private static HotelRuleView view(HotelSummary hotel, HotelVehicleTypeRule rule) {
    if (rule == null) {
      return new HotelRuleView(hotel.id(), hotel.name(), ALL_TYPES, Instant.EPOCH);
    }
    return new HotelRuleView(hotel.id(), hotel.name(), rule.getAllowedTypes(), rule.getUpdatedAt());
  }

  /**
   * Read model of a hotel's allowed vehicle types rule.
   *
   * @param hotelId the hotel id
   * @param hotelName the hotel name
   * @param allowedTypes the allowed vehicle types
   * @param updatedAt when the rule was last updated
   */
  public record HotelRuleView(
      UUID hotelId, String hotelName, Set<VehicleType> allowedTypes, Instant updatedAt) {}
}
