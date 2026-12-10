package com.riaride.accounts.internal.persistence;

import com.riaride.accounts.internal.domain.Stay;
import com.riaride.accounts.internal.domain.StayCode;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Stores the stays registered at check-in. */
public interface StayRepository extends JpaRepository<Stay, UUID> {

  /** Tells whether a stay already has this code. */
  boolean existsByStayCode(StayCode stayCode);

  /** Finds the stay with this code. */
  Optional<Stay> findByStayCode(StayCode stayCode);
}
