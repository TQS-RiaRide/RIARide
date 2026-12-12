package com.riaride.accounts.internal.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Reads the hotels of the group. */
public interface HotelRepository extends JpaRepository<Hotel, UUID> {

  /** Finds the hotel with exactly this name. */
  Optional<Hotel> findByName(String name);
}
