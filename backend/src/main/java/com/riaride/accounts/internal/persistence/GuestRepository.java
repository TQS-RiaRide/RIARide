package com.riaride.accounts.internal.persistence;

import com.riaride.accounts.internal.domain.Guest;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Stores guests' accounts. */
public interface GuestRepository extends JpaRepository<Guest, UUID> {

  /** Finds the guest who signed up with this stay. */
  Optional<Guest> findByStayId(UUID stayId);

  /** Tells whether a guest has already signed up with this stay. */
  boolean existsByStayId(UUID stayId);

  /** Tells whether a guest has exactly this email. */
  boolean existsByEmail(String email);

  /** Tells whether a guest is linked to this Keycloak user. */
  boolean existsByKeycloakId(String keycloakId);

  /** Finds the guest linked to this Keycloak user. */
  Optional<Guest> findByKeycloakId(String keycloakId);
}
