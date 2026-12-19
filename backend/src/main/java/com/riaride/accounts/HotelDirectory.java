package com.riaride.accounts;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public API of the accounts module that looks up the hotels of the group.
 *
 * <p>Other modules refer to a hotel through it without reaching into the accounts module's tables
 * (architecture, section 5).
 */
public interface HotelDirectory {

  /** Finds the hotel with this id; empty when no hotel of the group has it. */
  Optional<HotelSummary> findById(UUID id);

  /** Finds the hotel with exactly this name; empty when no hotel of the group has it. */
  Optional<HotelSummary> findByName(String name);

  /**
   * Returns every hotel of the group, sorted by name.
   *
   * <p>RIA-107: the hub list names each hub's hotel.
   */
  List<HotelSummary> findAll();
}
