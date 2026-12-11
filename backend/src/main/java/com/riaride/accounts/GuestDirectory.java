package com.riaride.accounts;

import java.util.Optional;
import java.util.UUID;

/** Public API of the accounts module for other modules that act on behalf of a guest. */
public interface GuestDirectory {

  /**
   * Finds the guest linked to this Keycloak user, if their stay is active today in Vila Ria.
   *
   * @return the guest, or empty when the user is not a guest or their stay has ended
   * @throws StayNotStartedException when today is before the check-in day of their stay
   */
  Optional<ActiveGuest> findActiveGuest(String keycloakId);

  /** Finds the id of the guest linked to this Keycloak user, whatever the state of their stay. */
  Optional<UUID> findGuestId(String keycloakId);

  /**
   * Finds the hotel of the stay of the guest linked to this Keycloak user, whatever its state.
   *
   * <p>RIA-116: the guest's routes come first.
   */
  Optional<UUID> findStayHotelId(String keycloakId);
}
